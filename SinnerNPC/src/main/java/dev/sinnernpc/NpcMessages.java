package dev.sinnernpc;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class NpcMessages {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexColors().build();
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private final SinnerNPCPlugin plugin;
    private YamlConfiguration messages;

    NpcMessages(SinnerNPCPlugin plugin) {
        this.plugin = plugin;
    }

    void load() throws IOException, InvalidConfigurationException {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        YamlConfiguration loaded = new YamlConfiguration();
        loaded.load(file);
        try (InputStreamReader reader = new InputStreamReader(
                Objects.requireNonNull(plugin.getResource("messages.yml")), StandardCharsets.UTF_8)) {
            loaded.setDefaults(YamlConfiguration.loadConfiguration(reader));
        }
        String format = loaded.getString("format", "legacy");
        if (!format.equalsIgnoreCase("legacy") && !format.equalsIgnoreCase("minimessage")) {
            throw new InvalidConfigurationException("messages.yml format must be legacy or minimessage");
        }
        messages = loaded;
    }

    Component format(String template, String... replacements) {
        Component result = messages.getString("format", "legacy").equalsIgnoreCase("minimessage")
                ? MINI.deserialize(template) : LEGACY.deserialize(template);
        if (replacements.length % 2 != 0) {
            throw new IllegalArgumentException("Expected placeholder/value pairs");
        }
        for (int i = 0; i < replacements.length; i += 2) {
            String placeholder = "{" + replacements[i] + "}";
            Component value = Component.text(replacements[i + 1]);
            result = result.replaceText(builder -> builder.matchLiteral(placeholder).replacement(value));
        }
        return result;
    }

    Component component(String key, String... replacements) {
        return format(Objects.requireNonNull(messages.getString(key), "Missing message: " + key), replacements);
    }

    void send(CommandSender sender, String key, String... replacements) {
        sender.sendMessage(prefixed(key, replacements));
    }

    Component prefixed(String key, String... replacements) {
        return component("prefix").append(component(key, replacements));
    }
}
