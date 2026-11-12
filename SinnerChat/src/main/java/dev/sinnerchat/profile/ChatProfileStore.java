package dev.sinnerchat.profile;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ChatProfileStore {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, ChatProfile> profiles = new HashMap<>();
    private boolean loadFailed;

    public ChatProfileStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "profiles.yml");
    }

    public void load() {
        if (!file.isFile()) {
            profiles.clear();
            loadFailed = false;
            return;
        }
        FileConfiguration config = new YamlConfiguration();
        Map<String, Set<String>> legacy;
        try {
            config.load(file);
            legacy = readLegacyUnlockedColors();
        } catch (IOException | InvalidConfigurationException | YAMLException exception) {
            loadFailed = true;
            plugin.getLogger().severe("Unable to load chat profiles; saving is disabled: " + exception.getMessage());
            return;
        }
        profiles.clear();
        loadFailed = false;
        if (!config.isConfigurationSection("profiles")) {
            return;
        }
        for (String id : config.getConfigurationSection("profiles").getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(id);
                profiles.put(uuid, new ChatProfile(
                    config.getString("profiles." + id + ".prefix", ""),
                    config.getString("profiles." + id + ".suffix", ""),
                    config.getString("profiles." + id + ".chat-color", ""),
                    readUnlockedColors(config, "profiles." + id + ".unlocked-chat-colors", legacy.get(id))
                ));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid player UUID in profiles.yml: " + id);
            }
        }
    }

    private Set<String> readUnlockedColors(FileConfiguration config, String path, Set<String> legacy) {
        Set<String> result = new HashSet<>(config.getStringList(path));
        if (legacy != null) {
            result.addAll(legacy);
        }
        return result;
    }

    private Map<String, Set<String>> readLegacyUnlockedColors() throws IOException {
        Map<String, Set<String>> result = new HashMap<>();
        // Bukkit drops null-valued keys when converting legacy YAML sets into sections.
        try (var reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            if (root instanceof Map<?, ?> rootMap && rootMap.get("profiles") instanceof Map<?, ?> profileMap) {
                for (var entry : profileMap.entrySet()) {
                    if (!(entry.getKey() instanceof String id) || !(entry.getValue() instanceof Map<?, ?> profile)
                        || !(profile.get("unlocked-chat-colors") instanceof Set<?> colors)) {
                        continue;
                    }
                    Set<String> unlocked = new HashSet<>();
                    for (Object value : colors) {
                        if (value instanceof String color) {
                            unlocked.add(color);
                        } else {
                            plugin.getLogger().warning("Ignoring invalid unlocked color for " + id + ": " + value);
                        }
                    }
                    result.put(id, unlocked);
                }
            }
        }
        return result;
    }

    public ChatProfile get(UUID playerId) {
        return profiles.getOrDefault(playerId, ChatProfile.EMPTY);
    }

    public void setPrefix(UUID playerId, String prefix) {
        ChatProfile current = get(playerId);
        profiles.put(playerId, current.withPrefix(prefix));
        save();
    }

    public void setSuffix(UUID playerId, String suffix) {
        ChatProfile current = get(playerId);
        profiles.put(playerId, current.withSuffix(suffix));
        save();
    }

    public void clear(UUID playerId, String field) {
        ChatProfile current = get(playerId);
        if (field.equalsIgnoreCase("prefix")) {
            profiles.put(playerId, current.withPrefix(""));
        } else {
            profiles.put(playerId, current.withSuffix(""));
        }
        save();
    }

    public void setChatColor(UUID playerId, String colorId) {
        profiles.put(playerId, get(playerId).withChatColor(colorId));
        save();
    }

    public boolean unlockChatColor(UUID playerId, String colorId) {
        ChatProfile current = get(playerId);
        if (current.unlockedChatColors().contains(colorId)) {
            return false;
        }
        Set<String> unlocked = new HashSet<>(current.unlockedChatColors());
        unlocked.add(colorId);
        profiles.put(playerId, current.withUnlockedChatColors(unlocked));
        if (!save()) {
            profiles.put(playerId, current);
            return false;
        }
        return true;
    }

    public boolean save() {
        if (loadFailed) {
            plugin.getLogger().severe("Cannot save chat profiles after a load failure.");
            return false;
        }
        FileConfiguration config = new YamlConfiguration();
        profiles.forEach((playerId, profile) -> {
            config.set("profiles." + playerId + ".prefix", profile.prefix());
            config.set("profiles." + playerId + ".suffix", profile.suffix());
            config.set("profiles." + playerId + ".chat-color", profile.chatColor());
            ArrayList<String> unlocked = new ArrayList<>(profile.unlockedChatColors());
            unlocked.sort(String::compareTo);
            config.set("profiles." + playerId + ".unlocked-chat-colors", unlocked);
        });
        Path temporary = null;
        try {
            temporary = Files.createTempFile(file.toPath().getParent(), "profiles-", ".tmp");
            config.save(temporary.toFile());
            Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException exception) {
            plugin.getLogger().severe("Unable to save chat profiles: " + exception.getMessage());
            return false;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException exception) {
                    plugin.getLogger().warning("Unable to delete temporary profile file: " + exception.getMessage());
                }
            }
        }
    }

    public record ChatProfile(String prefix, String suffix, String chatColor, Set<String> unlockedChatColors) {
        private static final ChatProfile EMPTY = new ChatProfile("", "", "", Set.of());

        public ChatProfile {
            unlockedChatColors = Set.copyOf(unlockedChatColors);
        }

        private ChatProfile withPrefix(String value) {
            return new ChatProfile(value, suffix, chatColor, unlockedChatColors);
        }

        private ChatProfile withSuffix(String value) {
            return new ChatProfile(prefix, value, chatColor, unlockedChatColors);
        }

        private ChatProfile withChatColor(String value) {
            return new ChatProfile(prefix, suffix, value, unlockedChatColors);
        }

        private ChatProfile withUnlockedChatColors(Set<String> value) {
            return new ChatProfile(prefix, suffix, chatColor, value);
        }
    }
}