package me.purpurcof.identica.addon.commandblocker.config;

import me.purpurcof.identica.addon.commandblocker.util.AliasNormalizer;
import me.whereareiam.configura.Configura;

import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class CommandBlockerConfiguration {

    private static final Logger LOGGER = Logger.getLogger(CommandBlockerConfiguration.class.getName());

    // null for the built-in defaults, which have nothing to read from
    private final Configura config;
    private final Path path;
    private volatile CommandBlockerConfig data;

    /**
     * Reads the settings file, and falls back to the built-in defaults when it cannot be read (a typo in the file,
     * for example). A blocker that fails to start would let every command through, so a broken file must not stop it:
     * the defaults allow nothing beyond Identica's own commands. {@link #reload()} reads the file again.
     *
     * @param base Identica's shared Configura instance ({@code IdenticaAPI.getConfigura()}); the settings file
     *             is read and written in the format Identica is configured with, using Identica's own copy of
     *             the library
     */
    public CommandBlockerConfiguration(Path dataDirectory, Configura base) {
        this.config = base.withDefaults(CommandBlockerConfigDefaults.class);
        this.path = dataDirectory.resolve("settings");

        CommandBlockerConfig loaded;
        try {
            loaded = load();
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Could not read " + path + "; using the built-in defaults, which allow no commands "
                    + "beyond Identica's own. Fix the file and reload Identica.", e);
            loaded = defaults();
        }

        this.data = loaded;
    }

    private CommandBlockerConfiguration(CommandBlockerConfig data) {
        this.config = null;
        this.path = null;
        this.data = data;
    }

    /**
     * The settings a fresh install starts with, without reading or writing any file. For when Identica's Configura
     * cannot be used at all.
     */
    public static CommandBlockerConfiguration builtInDefaults() {
        return new CommandBlockerConfiguration(defaults());
    }

    private static CommandBlockerConfig defaults() {
        return new CommandBlockerConfigDefaults().supply(new CommandBlockerConfig());
    }

    private CommandBlockerConfig load() {
        CommandBlockerConfig loaded = config.update(path, CommandBlockerConfig.class);
        warnAboutUnmatchableEntries(loaded);
        return loaded;
    }

    /**
     * Entries that contain repeated spaces, tabs or more than one leading slash are kept as configured, but can
     * never match a command line as it arrives. Warning about them keeps the mismatch visible without silently
     * broadening what the allow-list matches.
     */
    private void warnAboutUnmatchableEntries(CommandBlockerConfig loaded) {
        List<String> entries = loaded.getAllowedCommands();
        if (entries == null) return;

        for (int i = 0; i < entries.size(); i++) {
            String entry = entries.get(i);
            if (entry == null || entry.isBlank()) {
                LOGGER.warning("allowed-commands entry #" + (i + 1) + " is empty and will be ignored");
                continue;
            }
            if (AliasNormalizer.normalize(entry).startsWith("/")) {
                LOGGER.warning("allowed-commands entry #" + (i + 1) + " \"" + entry
                        + "\" has more than one leading slash and will never match a command");
                continue;
            }
            if (hasUnmatchableWhitespace(entry)) {
                LOGGER.warning("allowed-commands entry #" + (i + 1) + " \"" + entry
                        + "\" contains repeated spaces or a tab and will never match a command; use single spaces");
            }
        }
    }

    private static boolean hasUnmatchableWhitespace(String entry) {
        String trimmed = entry.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == ' ') {
                if (i + 1 < trimmed.length() && trimmed.charAt(i + 1) == ' ') return true;
            } else if (Character.isWhitespace(ch)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Reads the settings file again. A file that cannot be read is reported and the previous settings stay in use.
     *
     * @return whether the settings were reloaded
     */
    public boolean reload() {
        if (config == null) return false;

        try {
            data = load();
            return true;
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Could not read " + path + "; keeping the previous settings. Fix the file and reload Identica.", e);
            return false;
        }
    }

    public String getPrefix() {
        return data.getPrefix();
    }

    public List<String> getAllowedCommands() {
        return data.getAllowedCommands();
    }

    public String getBlockedMessage() {
        return data.getBlockedMessage();
    }
}