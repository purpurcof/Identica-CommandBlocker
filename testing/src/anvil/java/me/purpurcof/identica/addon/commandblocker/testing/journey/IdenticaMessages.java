package me.purpurcof.identica.addon.commandblocker.testing.journey;

import me.purpurcof.identica.addon.commandblocker.config.CommandBlockerConfig;
import me.whereareiam.configura.Config;
import me.whereareiam.configura.Configura;
import me.whereareiam.configura.type.Format;
import me.whereareiam.anvil.api.process.ProcessFiles;
import me.whereareiam.identica.model.config.Messages;
import me.whereareiam.identica.provider.credential.config.CredentialMessages;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The configuration a running proxy uses, read from the files it generated into the models the plugins read them
 * into. A journey expectation names a message through these models' getters, so it follows the configured text and
 * a renamed message no longer compiles. Test code never copies message text.
 */
public final class IdenticaMessages {

	/** Read as the plugins read it. */
	private static final Configura CONFIGURA = Config.builder().format(Format.YAML).module(new DateTimePatternModule()).build();

	private final ProcessFiles files;
	private final Map<String, Object> documents = new ConcurrentHashMap<>();

	/**
	 * @param files the proxy's workspace files
	 */
	IdenticaMessages(ProcessFiles files) {
		this.files = files;
	}

	/**
	 * Returns Identica's own messages.
	 */
	public Messages identica() {
		return read("identica/messages.yml", Messages.class);
	}

	/**
	 * Returns the Credential provider's messages, which its registration steps prompt with; the network must have
	 * the provider enabled.
	 */
	public CredentialMessages credential() {
		return read("identica/providers/Credential/messages.yml", CredentialMessages.class);
	}

	/**
	 * Returns the addon's own settings, which hold the message it answers a held back command with.
	 */
	public CommandBlockerConfig commandBlocker() {
		return read("identica-commandblocker/settings.yml", CommandBlockerConfig.class);
	}

	private <T> T read(String file, Class<T> type) {
		return type.cast(documents.computeIfAbsent(file, ignored -> {
			String content;
			try {
				content = files.read("plugins/" + file);
			} catch (IOException missing) {
				throw new IllegalStateException("The proxy generated no " + file, missing);
			}

			return CONFIGURA.read(content.getBytes(StandardCharsets.UTF_8), type);
		}));
	}
}