package me.purpurcof.identica.addon.commandblocker.velocity.listener;

import me.purpurcof.identica.addon.commandblocker.util.AliasNormalizer;

import java.util.Set;

/**
 * Decides whether a tab-complete request of a player who is still authenticating may reach the backend.
 *
 * <p>A request for plain chat is refused, because the backend answers it with the names of online players. A request
 * for a command is refused unless the command may be run while authenticating, so no other command can be completed
 * either. The text is compared with the allow-list as a command line would be, so a half-typed command name does not
 * pass just because it is the beginning of an allowed one.</p>
 */
final class TabCompletePolicy {

    private TabCompletePolicy() {}

    /**
     * Clients up to 1.12 say themselves whether the text is a command through the assume-command flag. From 1.13 on
     * that flag is gone and a command is sent with its leading slash, while chat completion text has none.
     *
     * @param assumeCommand the legacy assume-command flag
     * @param text          the text typed so far, as the client sent it
     * @return whether the request is for a command rather than for chat
     */
    static boolean isCommandRequest(boolean assumeCommand, String text) {
        if (assumeCommand) return true;

        return text != null && text.startsWith("/");
    }

    /**
     * @param text           the text typed so far, as the client sent it
     * @param commandRequest whether the request is for a command rather than for chat
     * @param allowedAliases the commands that may be run while authenticating, normalized
     * @return whether the request has to be dropped
     */
    static boolean shouldCancel(String text, boolean commandRequest, Set<String> allowedAliases) {
        if (text == null || text.isBlank()) return true;

        // chat completion is answered with the names of online players
        if (!commandRequest) return true;

        String normalized = AliasNormalizer.normalize(text);
        if (normalized.isEmpty()) return true;

        return !AliasNormalizer.matchesAllowed(allowedAliases, normalized);
    }
}
