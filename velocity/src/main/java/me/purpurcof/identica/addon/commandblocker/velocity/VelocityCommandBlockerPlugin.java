package me.purpurcof.identica.addon.commandblocker.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.EventManager;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.PlayerAvailableCommandsEvent;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.PluginManager;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import dev.faststats.ErrorTracker;
import dev.faststats.FastStatsContext;
import dev.faststats.Metrics;
import dev.faststats.velocity.FastStatsVelocity;
import me.purpurcof.identica.addon.commandblocker.collector.DefaultCommandDefinitionCollector;
import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfiguration;
import me.purpurcof.identica.addon.commandblocker.service.DefaultAuthenticationHoldService;
import me.purpurcof.identica.addon.commandblocker.service.DefaultCommandFilterService;
import me.purpurcof.identica.addon.commandblocker.velocity.listener.CommandBlockerListener;
import me.purpurcof.identica.addon.commandblocker.velocity.listener.TabCompleteFilterListener;
import me.whereareiam.identica.IdenticaAPI;
import org.slf4j.Logger;

import java.nio.file.Path;

@Plugin(
        id = "identica-commandblocker",
        name = "Identica-CommandBlocker",
        version = BuildConstants.VERSION,
        description = "Blocks commands during authentication",
        authors = {"purpurcof"},
        dependencies = {
                @Dependency(id = "identica"),
                @Dependency(id = "packetevents", optional = true)
        }
)
public class VelocityCommandBlockerPlugin {

    /**
     * Velocity runs the handlers with the highest value first, and {@code PostOrder.LAST} is this value. The
     * blocker has to come after every other handler: one that ran later could allow or forward the command again.
     */
    private static final short LAST = Short.MIN_VALUE + 1;

    private final Logger logger;
    private final EventManager eventManager;
    private final PluginManager pluginManager;
    private final Path dataDirectory;
    private final FastStatsVelocity fastStats;
    private volatile FastStatsContext context;
    private volatile ErrorTracker errorTracker;

    private volatile IdenticaAPI identica;
    private volatile DefaultCommandDefinitionCollector definitionCollector;
    private volatile DefaultAuthenticationHoldService heldConnections;
    private volatile DefaultCommandFilterService filterService;
    private volatile Object tabCompleteHandle;

    @Inject
    public VelocityCommandBlockerPlugin(
            Logger logger,
            @DataDirectory Path dataDirectory,
            EventManager eventManager,
            PluginManager pluginManager,
            FastStatsVelocity fastStats
    ) {
        this.logger = logger;
        this.eventManager = eventManager;
        this.pluginManager = pluginManager;
        this.dataDirectory = dataDirectory;
        this.fastStats = fastStats;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        installTabCompleteFilter();
        IdenticaAPI.whenReady(this::enable);

        startMetrics();
    }

    /**
     * Telemetry is optional: a failure to start it must not leave the blocker unregistered.
     */
    private void startMetrics() {
        try {
            ErrorTracker tracker = ErrorTracker.contextAware();
            FastStatsContext started = fastStats.builder()
                    .metrics(Metrics.Factory::create)
                    .errorTrackerService(tracker)
                    .build();
            context = started;
            errorTracker = tracker;
            started.ready();
        } catch (LinkageError | RuntimeException e) {
            logger.warn("Could not start FastStats; metrics and error tracking are disabled", e);
        }
    }

    private void enable(IdenticaAPI identica) {
        CommandBlockerConfiguration config;
        try {
            config = new CommandBlockerConfiguration(dataDirectory, identica.getConfigura());
        } catch (LinkageError | RuntimeException e) {
            // Stopping here would leave every command unblocked, so carry on with the built-in defaults
            logger.error("Could not set up the settings through Identica's Configura; the command blocker runs with its built-in "
                    + "defaults, which allow no commands beyond Identica's own, and the settings file is ignored. This addon must be "
                    + "able to see Identica's Configura classes.", e);
            config = CommandBlockerConfiguration.builtInDefaults();
        }

        this.identica = identica;
        DefaultCommandDefinitionCollector definitionCollector = new DefaultCommandDefinitionCollector(config, identica.getCommandService());
        this.definitionCollector = definitionCollector;
        identica.getEventManager().register(definitionCollector);

        DefaultAuthenticationHoldService heldConnections = new DefaultAuthenticationHoldService();
        this.heldConnections = heldConnections;
        identica.getEventManager().register(heldConnections);

        DefaultCommandFilterService filterService = new DefaultCommandFilterService(
                identica.getPendingScenarioService(), heldConnections, definitionCollector);
        this.filterService = filterService;

        CommandBlockerListener commandBlocker = new CommandBlockerListener(
                filterService, identica.getIdentityService(), config);
        eventManager.register(this, CommandExecuteEvent.class, LAST, commandBlocker::onEvent);

        TabCompleteFilterListener tabFilter = new TabCompleteFilterListener(
                filterService, definitionCollector);
        eventManager.register(this, PlayerAvailableCommandsEvent.class, LAST, tabFilter::onEvent);

        logger.info("Identica-CommandBlocker initialized");
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        FastStatsContext current = context;
        ErrorTracker tracker = errorTracker;
        context = null;
        errorTracker = null;
        if (current != null) current.shutdown();
        // the tracker replaces the JVM's uncaught exception handler, so it has to be detached again
        if (tracker != null) tracker.detachErrorContext();

        logger.info("Identica-CommandBlocker shutting down");

        Object handle = tabCompleteHandle;
        IdenticaAPI api = identica;
        DefaultCommandDefinitionCollector collector = definitionCollector;
        DefaultAuthenticationHoldService holds = heldConnections;
        tabCompleteHandle = null;
        identica = null;
        definitionCollector = null;
        filterService = null;
        heldConnections = null;

        if (handle != null) {
            try {
                PacketEventsHook.uninstall(handle);
            } catch (RuntimeException e) {
                logger.warn("Failed to unregister the tab-complete filter", e);
            }
        }

        if (api == null) return;

        if (collector != null) {
            try {
                api.getEventManager().unregister(collector);
            } catch (RuntimeException e) {
                logger.warn("Failed to unregister the command definition collector", e);
            }
        }
        if (holds != null) {
            try {
                api.getEventManager().unregister(holds);
            } catch (RuntimeException e) {
                logger.warn("Failed to unregister the authentication hold service", e);
            }
        }
    }

    /**
     * Registers the packet-level filter that stops blocked players from asking the backend for suggestions.
     *
     * <p>PacketEvents is optional: without it the plugin still blocks commands, but tab-complete requests of players
     * who are still authenticating cannot be filtered on Velocity, because its own event only covers clients on
     * 1.12.2 and below.</p>
     */
    private void installTabCompleteFilter() {
        if (!pluginManager.isLoaded("packetevents")) {
            logger.warn("PacketEvents is not installed, so tab-complete requests of players who are still authenticating "
                    + "cannot be filtered on Velocity: the backend can answer them with suggestions such as the names of "
                    + "online players. Install PacketEvents to close this gap.");
            return;
        }

        try {
            tabCompleteHandle = PacketEventsHook.install(this::getFilterService, this::getDefinitionCollector);
            logger.info("Tab-complete filter registered through PacketEvents");
        } catch (LinkageError | RuntimeException e) {
            logger.warn("PacketEvents is installed, but the tab-complete filter could not be registered; suggestions may "
                    + "reach players who are still authenticating", e);
        }
    }

    private DefaultCommandFilterService getFilterService() {
        return filterService;
    }

    private DefaultCommandDefinitionCollector getDefinitionCollector() {
        return definitionCollector;
    }
}
