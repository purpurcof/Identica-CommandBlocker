package me.purpurcof.identica.addon.commandblocker.velocity.listener;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Velocity Tab Complete Policy")
class TabCompletePolicyTest {

    private static final Set<String> ALLOWED = Set.of("login", "2fa", "identica enroll");

    @DisplayName("Drops plain chat completion, which would be answered with player names")
    @Test
    void dropsChatCompletion() {
        assertTrue(TabCompletePolicy.shouldCancel("Ste", false, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("tell me abo", false, ALLOWED));
    }

    @DisplayName("Drops completions for commands that may not be run while authenticating")
    @Test
    void dropsBlockedCommands() {
        assertTrue(TabCompletePolicy.shouldCancel("msg Steve", true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("/msg Steve", true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("/gamemode creative", true, ALLOWED));
    }

    @DisplayName("Lets completions for allowed commands through")
    @Test
    void allowsAllowedCommands() {
        assertFalse(TabCompletePolicy.shouldCancel("login hunter2", true, ALLOWED));
        assertFalse(TabCompletePolicy.shouldCancel("/login ", true, ALLOWED));
        assertFalse(TabCompletePolicy.shouldCancel("/2fa confirm", true, ALLOWED));
        assertFalse(TabCompletePolicy.shouldCancel("identica enroll", true, ALLOWED));
    }

    @DisplayName("A half-typed allowed command does not let the request through")
    @Test
    void doesNotAllowPartialCommandNames() {
        assertTrue(TabCompletePolicy.shouldCancel("logi", true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("2fa st", true, Set.of("2fa status")));
    }

    @DisplayName("A sub-command of an allowed command needs the parent in the allow-list, as for commands")
    @Test
    void followsTheSameRulesAsCommands() {
        assertTrue(TabCompletePolicy.shouldCancel("/2fa disable", true, Set.of("2fa status")));
        assertFalse(TabCompletePolicy.shouldCancel("/2fa status all", true, Set.of("2fa status")));
    }

    @DisplayName("Drops requests it cannot make sense of")
    @Test
    void dropsEmptyRequests() {
        assertTrue(TabCompletePolicy.shouldCancel(null, true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("", true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("   ", true, ALLOWED));
        assertTrue(TabCompletePolicy.shouldCancel("/", true, ALLOWED));
    }

    @DisplayName("Drops every request when nothing is allowed")
    @Test
    void dropsEverythingWithoutAnAllowList() {
        assertTrue(TabCompletePolicy.shouldCancel("login", true, Set.of()));
        assertTrue(TabCompletePolicy.shouldCancel("/login ", true, Set.of()));
    }

    @DisplayName("Treats a slash-less 1.13+ request as chat, not as a command")
    @Test
    void treatsSlashlessModernRequestAsChat() {
        assertTrue(TabCompletePolicy.isCommandRequest(false, "/login Ste"));
        assertTrue(TabCompletePolicy.shouldCancel("login Ste",
                TabCompletePolicy.isCommandRequest(false, "login Ste"), ALLOWED));
        assertFalse(TabCompletePolicy.shouldCancel("/login Ste",
                TabCompletePolicy.isCommandRequest(false, "/login Ste"), ALLOWED));
    }

    @DisplayName("Honours the legacy assume-command flag")
    @Test
    void honoursLegacyAssumeCommandFlag() {
        assertTrue(TabCompletePolicy.isCommandRequest(true, "login"));
        assertTrue(TabCompletePolicy.isCommandRequest(false, "/login"));
        assertFalse(TabCompletePolicy.isCommandRequest(false, "login"));
        assertFalse(TabCompletePolicy.isCommandRequest(false, null));
    }
}
