package dev.sinnercred;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

final class ChatMessages {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
        .character('&').hexColors().build();
    private static final LegacyComponentSerializer VAULT_TEXT = LegacyComponentSerializer.builder()
        .character('\u00a7').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final String[] DUPLICATE_MESSAGES = {
        "duplicate-warning", "case-detected", "case-entry", "case-none", "cases-usage",
        "case-confirmed", "case-confirmed-player", "case-not-found", "case-dismissed",
        "case-dismiss-usage", "case-usage", "infraction-usage", "infraction-count",
        "infraction-entry", "vote-start", "vote-entry", "vote-none", "vote-usage",
        "vote-accepted", "vote-rejected", "vote-result", "token-history-entry",
        "consumed-token-detected", "consumed-token-player", "consumed-token-blocked", "cleanup-disabled", "cleanup-usage",
        "cleanup-not-consumed", "cleanup-complete"
    };
    private final SinnerCredPlugin plugin;
    private YamlConfiguration messages;

    ChatMessages(SinnerCredPlugin plugin) {
        this.plugin = plugin;
    }

    void reload() throws IOException, InvalidConfigurationException {
        File file = new File(plugin.getDataFolder(), "ChatMessages.yml");
        boolean firstRun = !file.isFile();
        if (firstRun) {
            plugin.saveResource("ChatMessages.yml", false);
        }
        YamlConfiguration loaded = new YamlConfiguration();
        loaded.load(file);
        try (InputStreamReader reader = new InputStreamReader(
            Objects.requireNonNull(plugin.getResource("ChatMessages.yml")), StandardCharsets.UTF_8)) {
            loaded.setDefaults(YamlConfiguration.loadConfiguration(reader));
        }
        if (firstRun) {
            for (String key : new String[] {"prefix", "payment-sent", "payment-received", "no-permission",
                "player-only", "player-not-found", "invalid-amount", "insufficient-funds", "cannot-pay-self",
                "transaction-failed", "reloaded"}) {
                if (plugin.getConfig().isString("messages." + key)) {
                    loaded.set(key, plugin.getConfig().getString("messages." + key));
                }
            }
        }
        String format = loaded.getString("format", "legacy");
        if (!format.equalsIgnoreCase("legacy") && !format.equalsIgnoreCase("sinnerchat")) {
            throw new InvalidConfigurationException("ChatMessages.yml format must be legacy or sinnerchat");
        }
        boolean changed = firstRun;
        for (String key : DUPLICATE_MESSAGES) {
            if (!loaded.isSet(key)) {
                String template = Objects.requireNonNull(loaded.getString(key), "Missing default chat message: " + key);
                loaded.set(key, format.equalsIgnoreCase("sinnerchat") ? MINI.serialize(LEGACY.deserialize(template)) : template);
                changed = true;
            }
        }
        if (changed) {
            loaded.save(file);
        }
        messages = loaded;
    }

    void send(CommandSender sender, String key, String... replacements) {
        String prefix = messages.getString("prefix", "");
        String template = messages.getString(key);
        if (template == null) {
            plugin.getLogger().severe("Missing chat message: " + key);
            return;
        }
        sender.sendMessage(render(prefix + template, replacements));
    }

    Component component(String key, String... replacements) {
        String template = messages.getString(key);
        if (template == null) {
            throw new IllegalStateException("Missing chat message: " + key);
        }
        return render(template, replacements);
    }

    String text(String key) {
        return Objects.requireNonNull(messages.getString(key), "Missing chat message: " + key);
    }

    String vaultText(String key) {
        return VAULT_TEXT.serialize(component(key));
    }

    private Component render(String template, String... replacements) {
        String format = messages.getString("format", "legacy");
        Component result = format.equalsIgnoreCase("sinnerchat")
            ? MINI.deserialize(plugin.chatColors().expand(template))
            : LEGACY.deserialize(template);
        if (replacements.length % 2 != 0) {
            throw new IllegalArgumentException("Message replacements must be key/value pairs");
        }
        for (int i = 0; i < replacements.length; i += 2) {
            String placeholder = "{" + replacements[i] + "}";
            Component value = replacements[i].equals("token")
                ? tokenLink(replacements[i + 1])
                : Component.text(replacements[i + 1]);
            result = result.replaceText(builder -> builder.matchLiteral(placeholder).replacement(value));
        }
        return result;
    }

    private Component tokenLink(String token) {
        String lookup = plugin.commands().mainAlias("lookup");
        String root = plugin.commands().mainLabel();
        if (lookup == null) {
            lookup = plugin.commands().creditAlias("lookup");
            root = plugin.commands().creditLabel();
        }
        String command = lookup == null ? null : "/" + root + " " + lookup + " " + token;
        return tokenLink(token, command);
    }

    static Component tokenLink(String token, String command) {
        try {
            java.util.UUID.fromString(token);
        } catch (IllegalArgumentException exception) {
            return Component.text(token);
        }
        if (command == null) {
            return Component.text(token);
        }
        return Component.text(token.substring(0, 8))
            .clickEvent(ClickEvent.runCommand(command))
            .hoverEvent(HoverEvent.showText(Component.text(token)));
    }

    static Component format(String template, String format, String... replacements) {
        Component result = format.equalsIgnoreCase("sinnerchat")
            ? MINI.deserialize(template) : LEGACY.deserialize(template);
        if (replacements.length % 2 != 0) {
            throw new IllegalArgumentException("Message replacements must be key/value pairs");
        }
        for (int i = 0; i < replacements.length; i += 2) {
            String placeholder = "{" + replacements[i] + "}";
            Component value = Component.text(replacements[i + 1]);
            result = result.replaceText(builder -> builder.matchLiteral(placeholder).replacement(value));
        }
        return result;
    }
}
