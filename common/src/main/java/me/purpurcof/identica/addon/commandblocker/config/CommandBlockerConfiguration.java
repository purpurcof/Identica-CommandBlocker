package me.purpurcof.identica.addon.commandblocker.config;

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
        return config.update(path, CommandBlockerConfig.class);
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