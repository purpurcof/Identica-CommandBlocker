package me.purpurcof.identica.addon.commandblocker;

import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfig;
import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfiguration;
import me.whereareiam.configura.Config;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the configuration through a plain Configura instance, the same type of object
 * {@code IdenticaAPI.getConfigura()} hands to the plugins at runtime.
 */
@DisplayName("Command Blocker Configuration")
class CommandBlockerConfigurationTest {

    @TempDir
    Path dataDirectory;

    private CommandBlockerConfiguration create() {
        return new CommandBlockerConfiguration(dataDirectory, Config.configured());
    }

    private Path settingsFile() throws IOException {
        try (Stream<Path> files = Files.list(dataDirectory)) {
            return files.filter(path -> path.getFileName().toString().startsWith("settings")).findFirst().orElseThrow();
        }
    }

    @DisplayName("Creates the settings file and fills in the defaults")
    @Test
    void createsFileWithDefaults() throws IOException {
        CommandBlockerConfiguration config = create();

        assertTrue(Files.exists(settingsFile()));
        assertTrue(config.getAllowedCommands().isEmpty(), "Identica's own login commands are allowed without listing them");
        assertNotNull(config.getPrefix());
        assertNotNull(config.getBlockedMessage());
    }

    @DisplayName("A second instance reads back what the first one wrote")
    @Test
    void roundTrips() {
        List<String> first = List.copyOf(create().getAllowedCommands());

        assertEquals(first, List.copyOf(create().getAllowedCommands()));
    }

    @DisplayName("Entries the server owner adds are kept across reloads")
    @Test
    void addedEntriesAreKept() throws IOException {
        CommandBlockerConfiguration config = create();
        Path file = settingsFile();
        Files.writeString(file, Files.readString(file).replaceAll("(?m)^(allowed-commands|allowedCommands):.*$", "$1:\n  - \"rules\""));

        assertTrue(config.reload());

        assertEquals(List.of("rules"), config.getAllowedCommands());
    }

    @DisplayName("A broken file during reload keeps the previous settings instead of throwing")
    @Test
    void keepsPreviousSettingsWhenReloadFails() throws IOException {
        CommandBlockerConfiguration config = create();
        Path file = settingsFile();
        Files.writeString(file, Files.readString(file).replaceAll("(?m)^(allowed-commands|allowedCommands):.*$", "$1:\n  - \"rules\""));
        assertTrue(config.reload());

        Files.writeString(file, "{{{ not: [valid\n\t- : ::");

        assertFalse(assertDoesNotThrow(config::reload));
        assertEquals(List.of("rules"), config.getAllowedCommands());
    }

    @DisplayName("A settings file that cannot be read does not stop the blocker; it falls back to the defaults")
    @Test
    void fallsBackWhenTheFileIsBroken() throws IOException {
        create();
        Files.writeString(settingsFile(), "{{{ not: [valid\n\t- : ::");

        CommandBlockerConfiguration config = assertDoesNotThrow(this::create);

        assertTrue(config.getAllowedCommands().isEmpty());
        assertNotNull(config.getPrefix());
        assertNotNull(config.getBlockedMessage());
    }

    @DisplayName("The built-in defaults need no file and allow nothing beyond Identica's own commands")
    @Test
    void builtInDefaultsNeedNoFile() {
        CommandBlockerConfiguration config = CommandBlockerConfiguration.builtInDefaults();

        assertTrue(config.getAllowedCommands().isEmpty());
        assertNotNull(config.getPrefix());
        assertNotNull(config.getBlockedMessage());

        config.reload();

        assertNotNull(config.getBlockedMessage());
    }

    @DisplayName("Warns once per unmatchable allow-list entry and stays quiet for normal entries")
    @Test
    void warnsAboutUnmatchableEntries() throws IOException {
        CommandBlockerConfiguration config = create();
        Path file = settingsFile();
        String content = Files.readString(file);
        Files.writeString(file, content.replaceAll("(?m)^(allowed-commands|allowedCommands):.*$",
                "$1:\n  - \"2fa  status\"\n  - \"//login\"\n  - \"rules\"\n  - \"\""));

        Logger logger = Logger.getLogger(CommandBlockerConfiguration.class.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            config.reload();
        } finally {
            logger.removeHandler(handler);
        }

        List<String> messages = records.stream().map(LogRecord::getMessage).toList();
        assertEquals(3, messages.size(), messages.toString());
        assertTrue(messages.get(0).contains("entry #1"), messages.get(0));
        assertTrue(messages.get(1).contains("entry #2"), messages.get(1));
        assertTrue(messages.get(2).contains("entry #4"), messages.get(2));
        assertFalse(messages.stream().anyMatch(message -> message.contains("\"rules\"")), messages.toString());
        assertEquals(List.of("2fa  status", "//login", "rules", ""), config.getAllowedCommands());
    }

    @DisplayName("Warns about an allow-list entry that contains a tab")
    @Test
    void warnsAboutTabEntry() throws Exception {
        CommandBlockerConfig data = new CommandBlockerConfig();
        data.setAllowedCommands(List.of("2fa\tstatus"));

        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(CommandBlockerConfiguration.class.getName());
        logger.addHandler(handler);
        try {
            var method = CommandBlockerConfiguration.class.getDeclaredMethod("warnAboutUnmatchableEntries", CommandBlockerConfig.class);
            method.setAccessible(true);
            method.invoke(create(), data);
        } finally {
            logger.removeHandler(handler);
        }

        List<String> messages = records.stream().map(LogRecord::getMessage).toList();
        assertEquals(1, messages.size(), messages.toString());
        assertTrue(messages.get(0).contains("entry #1"), messages.get(0));
        assertTrue(messages.get(0).contains("tab"), messages.get(0));
    }
}
