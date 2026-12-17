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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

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
                String skinName = section.getString(key + ".skin-name", "");
                String skinUuidValue = section.getString(key + ".skin-uuid", "");
                UUID skinUuid = skinUuidValue.isEmpty() ? null : SkinSources.playerUuid(skinUuidValue);
                String displayName = section.getString(key + ".display-name", name);
                boolean nameVisible = section.getBoolean(key + ".name-visible", true);
                NpcDefinition.LookMode lookMode = NpcDefinition.LookMode.valueOf(
                        section.getString(key + ".look-mode", "OFF"));
                String skinTexture = section.getString(key + ".skin-texture", "");
                boolean slimSkin = section.getBoolean(key + ".slim-skin", false);
                Map<EquipmentSlot, ItemStack> equipment = new LinkedHashMap<>();
                ConfigurationSection equipmentSection = section.getConfigurationSection(key + ".equipment");
                if (equipmentSection != null) {
                    for (String slotName : equipmentSection.getKeys(false)) {
                        EquipmentSlot slot = EquipmentSlot.valueOf(slotName);
                        if (!supportedEquipment(slot) || !equipmentSection.isItemStack(slotName)) {
                            throw new IllegalArgumentException("invalid equipment slot or item: " + slotName);
                        }
                        equipment.put(slot, equipmentSection.getItemStack(slotName));
                    }
                } else if (section.contains(key + ".equipment")) {
                    throw new IllegalArgumentException("equipment must be a section");
                }
                EntityType type = EntityType.valueOf(typeName);
                if ((type != EntityType.PLAYER && (!type.isAlive() || !type.isSpawnable()))
                        || name == null || name.isBlank() || displayName == null
                        || location == null || location.getWorld() == null
                        || (!skinName.isEmpty()
                            && (type != EntityType.PLAYER || !NpcDefinition.validSkinName(skinName)))
                        || (!skinTexture.isEmpty() && (type != EntityType.PLAYER
                            || !skinTexture.matches("[a-z0-9_-]{1,64}")))
                        || (!skinName.isEmpty() && !skinTexture.isEmpty())
                        || (!skinUuidValue.isEmpty() && (skinUuid == null || type != EntityType.PLAYER
                            || !skinName.isEmpty() || !skinTexture.isEmpty()))) {
                    throw new IllegalArgumentException("invalid NPC fields or unavailable world");
                }
                definitions.put(id, new NpcDefinition(id, type, name, location, command, hologramText,
                        skinName, displayName, nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid));
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new InvalidConfigurationException("Invalid NPC " + key + ": " + exception.getMessage(), exception);
            }
        }
        return definitions;
    }

    private static boolean supportedEquipment(EquipmentSlot slot) {
        return switch (slot) {
            case HAND, OFF_HAND, HEAD, CHEST, LEGS, FEET -> true;
            default -> false;
        };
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
            yaml.set(path + ".skin-name", npc.skinName());
            if (npc.skinUuid() != null) {
                yaml.set(path + ".skin-uuid", npc.skinUuid().toString());
            }
            yaml.set(path + ".display-name", npc.displayName());
            yaml.set(path + ".name-visible", npc.nameVisible());
            yaml.set(path + ".look-mode", npc.lookMode().name());
            yaml.set(path + ".skin-texture", npc.skinTexture());
            yaml.set(path + ".slim-skin", npc.slimSkin());
            npc.equipment().forEach((slot, item) -> yaml.set(path + ".equipment." + slot.name(), item));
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
