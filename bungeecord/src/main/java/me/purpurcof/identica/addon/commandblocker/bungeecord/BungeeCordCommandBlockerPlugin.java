package me.purpurcof.identica.addon.commandblocker.bungeecord;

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

    @Override
    public void onEnable() {
        context = FastStatsBungee.builder(this)
                .metrics(Metrics.Factory::create)
                .build();
        context.ready();

        IdenticaAPI.whenReady(this::enable);
    }

    private void enable(IdenticaAPI identica) {
        CommandBlockerConfiguration config;
        try {
            config = new CommandBlockerConfiguration(getDataFolder().toPath(), identica.getConfigura());
        } catch (LinkageError | RuntimeException e) {
            getLogger().log(Level.SEVERE, "Could not set up the settings through Identica's Configura; the command blocker will NOT work. This addon must be able to see Identica's Configura classes.", e);
            return;
        }

        DefaultCommandDefinitionCollector definitionCollector = new DefaultCommandDefinitionCollector(config, identica.getCommandService());
        identica.getEventManager().register(definitionCollector);

        DefaultAuthenticationHoldService heldConnections = new DefaultAuthenticationHoldService();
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
        context = null;
        if (current != null) current.shutdown();

        getLogger().info("Identica-CommandBlocker shutting down");
    }
}