package me.purpurcof.identica.addon.commandblocker.velocity;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import me.purpurcof.identica.addon.commandblocker.collector.CommandDefinitionCollector;
import me.purpurcof.identica.addon.commandblocker.service.CommandFilterService;
import me.purpurcof.identica.addon.commandblocker.velocity.listener.TabCompletePacketListener;

import java.util.function.Supplier;

/**
 * Keeps the PacketEvents references in one place, so the plugin still starts when PacketEvents is not installed: this
 * class is only loaded once the plugin manager has reported PacketEvents as present.
 */
final class PacketEventsHook {

    private PacketEventsHook() {}

    /**
     * @return a handle for {@link #uninstall(Object)} on shutdown
     */
    static Object install(Supplier<CommandFilterService> filterService,
                          Supplier<CommandDefinitionCollector> definitionCollector) {
        return PacketEvents.getAPI().getEventManager().registerListener(
                new TabCompletePacketListener(filterService, definitionCollector),
                PacketListenerPriority.NORMAL);
    }

    static void uninstall(Object handle) {
        PacketEvents.getAPI().getEventManager().unregisterListener((PacketListenerCommon) handle);
    }
}
