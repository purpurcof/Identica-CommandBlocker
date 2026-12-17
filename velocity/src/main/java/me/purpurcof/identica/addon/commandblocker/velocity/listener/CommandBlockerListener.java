package me.purpurcof.identica.addon.commandblocker.velocity.listener;

import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.proxy.Player;
import lombok.RequiredArgsConstructor;
import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfiguration;
import me.purpurcof.identica.addon.commandblocker.service.CommandFilterService;
import me.purpurcof.identica.addon.commandblocker.util.BlockedMessageFormatter;
import me.whereareiam.identica.Serializer;
import me.whereareiam.identica.identity.IdentityService;
import me.whereareiam.identica.identity.actor.Identity;
import me.whereareiam.keystone.model.SerializerContent;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Denies the commands of players that are still authenticating, unless they are one of Identica's own.
 *
 * <p>Registered after every other handler, so it sees the command that would actually run: a handler that rewrote
 * the command is judged by the rewrite, and one that allowed or forwarded it cannot undo the denial afterward.</p>
 */
@RequiredArgsConstructor
public class CommandBlockerListener {

    private static final Logger LOGGER = Logger.getLogger(CommandBlockerListener.class.getName());

    /**
     * Shown when a signed command has to be refused and no configured message can be rendered.
     */
    private static final String DISCONNECT_FALLBACK = "You must authenticate before using this command.";

    private final CommandFilterService commandFilterService;
    private final IdentityService identityService;
    private final CommandBlockerConfiguration config;

    public void onEvent(@NotNull CommandExecuteEvent event) {
        try {
            if (!(event.getCommandSource() instanceof Player player)) return;

            CommandExecuteEvent.CommandResult current = event.getResult();
            // someone already refused it: nothing left to enforce, and the player was already told
            if (current != null && !current.isAllowed() && !current.isForwardToServer()) return;

            String commandLine = effectiveCommand(event, current);
            if (commandLine == null || commandLine.isBlank()) return;

            UUID playerUUID = player.getUniqueId();
            if (!commandFilterService.isBlocked(playerUUID)) return;

            if (commandFilterService.isAllowed(playerUUID, commandLine)) return;

            event.setResult(CommandExecuteEvent.CommandResult.denied());

            Identity identity = identityService.findByConnectionUniqueId(playerUUID).orElse(null);
            if (isSignedWithArguments(event)) {
                // Velocity cannot refuse a command that carries signed arguments: it disconnects the player with
                // "illegal protocol state" and logs a fatal error. The refusal stands, but the player at least gets
                // told why, which the generic message does not do.
                LOGGER.log(Level.FINE, "Refused a signed command of " + player.getUsername() + "; the player is disconnected");
                Component reason = identity == null ? null : blockedMessage(identity);
                player.disconnect(reason != null ? reason : Component.text(DISCONNECT_FALLBACK));
                return;
            }

            if (identity == null) return;

            Component message = blockedMessage(identity);
            if (message != null) identity.sendMessage(message);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error while filtering command", e);
            event.setResult(CommandExecuteEvent.CommandResult.denied());
        }
    }

    /**
     * The command as it would run: a handler that replaced it with {@code CommandResult.command(...)} changed what
     * runs, and what the player typed no longer matters.
     */
    private static String effectiveCommand(CommandExecuteEvent event, CommandExecuteEvent.CommandResult current) {
        if (current != null) {
            Optional<String> replacement = current.getCommand();
            if (replacement.isPresent()) return replacement.get();
        }

        return event.getCommand();
    }

    private static boolean isSignedWithArguments(CommandExecuteEvent event) {
        CommandExecuteEvent.InvocationInfo info = event.getInvocationInfo();
        return info != null && info.signedState() == CommandExecuteEvent.SignedState.SIGNED_WITH_ARGS;
    }

    /**
     * @return the rendered blocked message, or {@code null} when there is none to show
     */
    private Component blockedMessage(@NotNull Identity identity) {
        String blockedMessage = config.getBlockedMessage();
        if (blockedMessage == null || blockedMessage.isBlank()) return null;

        String formatted = BlockedMessageFormatter.formatBlocked(config.getPrefix(), blockedMessage);
        SerializerContent content = SerializerContent.builder()
                .receiver(identity)
                .message(formatted)
                .build();
        return Serializer.serialize(content);
    }
}