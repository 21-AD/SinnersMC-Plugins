package dev.sinnerchat.profile;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

public final class ChatProfileStore {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, ChatProfile> profiles = new HashMap<>();

    public ChatProfileStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "profiles.yml");
    }

    public void load() {
        profiles.clear();
        if (!file.isFile()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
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
                    new HashSet<>(config.getStringList("profiles." + id + ".unlocked-chat-colors"))
                ));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Ignoring invalid player UUID in profiles.yml: " + id);
            }
        }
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
        save();
        return true;
    }

    public void save() {
        FileConfiguration config = new YamlConfiguration();
        profiles.forEach((playerId, profile) -> {
            config.set("profiles." + playerId + ".prefix", profile.prefix());
            config.set("profiles." + playerId + ".suffix", profile.suffix());
            config.set("profiles." + playerId + ".chat-color", profile.chatColor());
            config.set("profiles." + playerId + ".unlocked-chat-colors", profile.unlockedChatColors());
        });
        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Unable to save chat profiles: " + exception.getMessage());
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