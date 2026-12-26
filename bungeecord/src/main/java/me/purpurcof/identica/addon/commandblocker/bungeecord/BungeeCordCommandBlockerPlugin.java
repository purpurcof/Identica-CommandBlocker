package me.purpurcof.identica.addon.commandblocker.bungeecord;

import dev.faststats.ErrorTracker;
import dev.faststats.FastStatsContext;
import dev.faststats.Metrics;
import dev.faststats.bungee.FastStatsBungee;
import me.purpurcof.identica.addon.commandblocker.collector.DefaultCommandDefinitionCollector;
import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfiguration;
import me.purpurcof.identica.addon.commandblocker.service.DefaultAuthenticationHoldService;
import me.purpurcof.identica.addon.commandblocker.service.DefaultCommandFilterService;
import me.purpurcof.identica.addon.commandblocker.bungeecord.listener.CommandBlockerListener;
import me.purpurcof.identica.addon.commandblocker.bungeecord.listener.TabCompleteFilterListener;
import me.whereareiam.identica.IdenticaAPI;
import net.md_5.bungee.api.plugin.Plugin;

import java.util.logging.Level;

public class BungeeCordCommandBlockerPlugin extends Plugin {

    private volatile FastStatsContext context;
    private volatile ErrorTracker errorTracker;
    private volatile IdenticaAPI identica;
    private volatile DefaultCommandDefinitionCollector definitionCollector;
    private volatile DefaultAuthenticationHoldService heldConnections;
    private volatile boolean stopped;

    @Override
    public void onEnable() {
        // a plugin reload enables this plugin again, in the same JVM
        stopped = false;
        IdenticaAPI.whenReady(this::enable);

        startMetrics();
    }

    /**
     * Telemetry is optional: a failure to start it must not leave the blocker unregistered.
     */
    private void startMetrics() {
        try {
            ErrorTracker tracker = ErrorTracker.contextAware();
            FastStatsContext started = FastStatsBungee.builder(this)
                    .metrics(Metrics.Factory::create)
                    .errorTrackerService(tracker)
                    .build();
            context = started;
            errorTracker = tracker;
            started.ready();
        } catch (LinkageError | RuntimeException e) {
            getLogger().log(Level.WARNING, "Could not start FastStats; metrics and error tracking are disabled", e);
        }
    }

    private void enable(IdenticaAPI identica) {
        // Identica can become ready after this plugin was disabled
        if (stopped) return;

        CommandBlockerConfiguration config;
        try {
            config = new CommandBlockerConfiguration(getDataFolder().toPath(), identica.getConfigura());
        } catch (LinkageError | RuntimeException e) {
            // Stopping here would leave every command unblocked, so carry on with the built-in defaults
            getLogger().log(Level.SEVERE, "Could not set up the settings through Identica's Configura; the command blocker runs with its "
                    + "built-in defaults, which allow no commands beyond Identica's own, and the settings file is ignored. This addon must "
                    + "be able to see Identica's Configura classes.", e);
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

        CommandBlockerListener commandBlocker = new CommandBlockerListener(
                filterService, identica.getIdentityService(), config);
        TabCompleteFilterListener tabFilter = new TabCompleteFilterListener(
                filterService, definitionCollector);

        getProxy().getPluginManager().registerListener(this, commandBlocker);
        getProxy().getPluginManager().registerListener(this, tabFilter);
        getLogger().info("Identica-CommandBlocker enabled");
    }

    @Override
    public void onDisable() {
        FastStatsContext current = context;
        ErrorTracker tracker = errorTracker;
        context = null;
        errorTracker = null;
        if (current != null) current.shutdown();
        // the tracker replaces the JVM's uncaught exception handler, so it has to be detached again
        if (tracker != null) tracker.detachErrorContext();

        getLogger().info("Identica-CommandBlocker shutting down");
        stopped = true;

        // Without this a plugin reload leaves the old listeners and collector running next to the new ones
        getProxy().getPluginManager().unregisterListeners(this);

        IdenticaAPI api = identica;
        DefaultCommandDefinitionCollector collector = definitionCollector;
        DefaultAuthenticationHoldService holds = heldConnections;
        identica = null;
        definitionCollector = null;
        heldConnections = null;
        if (api == null) return;

        if (collector != null) {
            try {
                api.getEventManager().unregister(collector);
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Failed to unregister the command definition collector", e);
            }
        }
        if (holds != null) {
            try {
                api.getEventManager().unregister(holds);
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Failed to unregister the authentication hold service", e);
            }
        }
    }
}
