package dev.sinnernpc;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

public final class NpcStore {
    private final File file;

    public NpcStore(File file) {
        this.file = file;
    }

    public Map<UUID, NpcDefinition> load() throws IOException, InvalidConfigurationException {
        Map<UUID, NpcDefinition> definitions = new LinkedHashMap<>();
        if (!file.exists()) {
            return definitions;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        ConfigurationSection section = yaml.getConfigurationSection("npcs");
        if (section == null) {
            if (yaml.contains("npcs")) {
                throw new InvalidConfigurationException("npcs must be a section");
            }
            return definitions;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                String typeName = section.getString(key + ".type");
                String name = section.getString(key + ".name");
                Location location = section.getLocation(key + ".location");
                String command = section.getString(key + ".click-command", "");
                String hologramText = section.getString(key + ".hologram-text", "");
                EntityType type = EntityType.valueOf(typeName);
                if (!type.isAlive() || !type.isSpawnable() || type == EntityType.PLAYER
                        || name == null || name.isBlank() || location == null || location.getWorld() == null) {
                    throw new IllegalArgumentException("invalid NPC fields or unavailable world");
                }
                definitions.put(id, new NpcDefinition(id, type, name, location, command, hologramText));
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new InvalidConfigurationException("Invalid NPC " + key + ": " + exception.getMessage(), exception);
            }
        }
        return definitions;
    }

    public void save(Map<UUID, NpcDefinition> definitions) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        for (NpcDefinition npc : definitions.values()) {
            String path = "npcs." + npc.id();
            yaml.set(path + ".type", npc.type().name());
            yaml.set(path + ".name", npc.name());
            yaml.set(path + ".location", npc.location());
            yaml.set(path + ".click-command", npc.clickCommand());
            yaml.set(path + ".hologram-text", npc.hologramText());
        }
        File parent = file.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Unable to create " + parent);
        }
        File temporary = File.createTempFile("npcs-", ".tmp", parent);
        try {
            yaml.save(temporary);
            try {
                java.nio.file.Files.move(temporary.toPath(), file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                java.nio.file.Files.move(temporary.toPath(), file.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            java.nio.file.Files.deleteIfExists(temporary.toPath());
        }
    }
}
