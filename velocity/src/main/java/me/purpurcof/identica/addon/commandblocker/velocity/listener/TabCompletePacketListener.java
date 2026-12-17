package me.purpurcof.identica.addon.commandblocker.velocity.listener;

import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTabComplete;
import lombok.RequiredArgsConstructor;
import me.purpurcof.identica.addon.commandblocker.collector.CommandDefinitionCollector;
import me.purpurcof.identica.addon.commandblocker.service.CommandFilterService;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Drops the tab-complete requests of players who are still authenticating.
 *
 * <p>Velocity's {@code TabCompleteEvent} only covers clients on 1.12.2 and below and reports the server's answer, not
 * the request, so the requests themselves are judged here before they are forwarded. Those for commands that may be
 * run while authenticating are let through; everything else, plain chat included, is dropped, so the backend cannot
 * answer with suggestions such as the names of online players.</p>
 */
@RequiredArgsConstructor
public class TabCompletePacketListener implements PacketListener {

    private final Supplier<CommandFilterService> filterService;
    private final Supplier<CommandDefinitionCollector> definitionCollector;

    @Override
    public void onPacketReceive(@NotNull PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.TAB_COMPLETE) return;
        if (event.isCancelled()) return;

        CommandFilterService filters = filterService.get();
        CommandDefinitionCollector definitions = definitionCollector.get();
        if (filters == null || definitions == null) return;

        // a connection without a UUID is not one Identica follows, which isBlocked() takes into account
        if (!filters.isBlocked(event.getUser().getUUID())) return;

        boolean cancel;
        try {
            WrapperPlayClientTabComplete request = new WrapperPlayClientTabComplete(event);
            String text = request.getText();
            cancel = TabCompletePolicy.shouldCancel(text, isCommandRequest(request, text),
                    definitions.getAllowedDuringAuthAliases());
        } catch (RuntimeException e) {
            // a request that cannot be read is dropped: it must not reach the backend unjudged
            cancel = true;
        }

        if (cancel) event.setCancelled(true);
    }

    /**
     * Clients up to 1.12 say themselves whether the text is a command. From 1.13 on the flag is gone and a command is
     * sent without its leading slash, so its request cannot be told apart from chat: it is judged as a command, and
     * only the allow-list lets it through.
     */
    @SuppressWarnings("deprecation")
    private static boolean isCommandRequest(WrapperPlayClientTabComplete request, String text) {
        if (request.getTransactionId().isPresent() || request.isAssumeCommand()) return true;
        return text != null && text.startsWith("/");
    }
}
