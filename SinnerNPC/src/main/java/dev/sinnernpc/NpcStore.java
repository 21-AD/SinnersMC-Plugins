package dev.sinnernpc;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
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
                if (section.contains(key + ".target-server") && !section.isString(key + ".target-server")) {
                    throw new IllegalArgumentException("invalid target server");
                }
                String targetServer = section.getString(key + ".target-server", "");
                if (!targetServer.isEmpty() && !targetServer.matches("[A-Za-z0-9_.-]{1,128}")) {
                    throw new IllegalArgumentException("invalid target server");
                }
                String hologramText = section.getString(key + ".hologram-text", "");
                String skinName = section.getString(key + ".skin-name", "");
                String skinUuidValue = section.getString(key + ".skin-uuid", "");
                UUID skinUuid = skinUuidValue.isEmpty() ? null : SkinSources.playerUuid(skinUuidValue);
                String skinValue = section.getString(key + ".skin-value", "");
                String skinSignature = section.getString(key + ".skin-signature", "");
                NpcDefinition.SignedSkin signedSkin = skinValue.isEmpty() && skinSignature.isEmpty()
                        ? null : new NpcDefinition.SignedSkin(skinValue, skinSignature);
                ConfigurationSection ageSection = section.getConfigurationSection(key + ".age");
                NpcDefinition.AgeSettings age = null;
                if (ageSection != null) {
                    if (!ageSection.isInt("ticks") || !ageSection.isBoolean("locked")) {
                        throw new IllegalArgumentException("invalid age settings");
                    }
                    age = new NpcDefinition.AgeSettings(ageSection.getInt("ticks"), ageSection.getBoolean("locked"));
                } else if (section.contains(key + ".age")) {
                    throw new IllegalArgumentException("age must be a section");
                }
                String displayName = section.getString(key + ".display-name", name);
                boolean nameVisible = section.getBoolean(key + ".name-visible", true);
                NpcDefinition.LookMode lookMode = NpcDefinition.LookMode.valueOf(
                        section.getString(key + ".look-mode", "OFF"));
                String skinTexture = section.getString(key + ".skin-texture", "");
                boolean slimSkin = section.getBoolean(key + ".slim-skin", false);
                if (section.contains(key + ".viewer-skin") && !section.isBoolean(key + ".viewer-skin")) {
                    throw new IllegalArgumentException("invalid viewer skin mode");
                }
                boolean viewerSkin = section.getBoolean(key + ".viewer-skin", false);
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
                NpcDefinition.WanderSettings wander = null;
                ConfigurationSection wanderSection = section.getConfigurationSection(key + ".wander");
                if (wanderSection != null) {
                    if (!wanderSection.isInt("radius")) {
                        throw new IllegalArgumentException("invalid wander radius");
                    }
                    wander = new NpcDefinition.WanderSettings(
                            wanderSection.getLocation("anchor"), wanderSection.getInt("radius"));
                } else if (section.contains(key + ".wander")) {
                    throw new IllegalArgumentException("wander must be a section");
                }
                List<NpcDefinition.Waypoint> waypoints = new ArrayList<>();
                if (section.contains(key + ".route-reverse") && !section.isBoolean(key + ".route-reverse")) {
                    throw new IllegalArgumentException("invalid route mode");
                }
                boolean reverseRoute = section.getBoolean(key + ".route-reverse", false);
                if (section.contains(key + ".spawned") && !section.isBoolean(key + ".spawned")) {
                    throw new IllegalArgumentException("invalid spawned state");
                }
                boolean spawned = section.getBoolean(key + ".spawned", true);
                Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>();
                ConfigurationSection flagsSection = section.getConfigurationSection(key + ".flags");
                if (flagsSection != null) {
                    for (String nameKey : flagsSection.getKeys(false)) {
                        if (!flagsSection.isBoolean(nameKey)) {
                            throw new IllegalArgumentException("invalid flag: " + nameKey);
                        }
                        NpcDefinition.Flag flag = NpcDefinition.Flag.valueOf(nameKey);
                        if (!flag.supports(type)) {
                            throw new IllegalArgumentException("flag is incompatible with NPC type: " + nameKey);
                        }
                        flags.put(flag, flagsSection.getBoolean(nameKey));
                    }
                } else if (section.contains(key + ".flags")) {
                    throw new IllegalArgumentException("flags must be a section");
                }
                Map<NpcMobProperty, String> properties = new LinkedHashMap<>();
                ConfigurationSection propertySection = section.getConfigurationSection(key + ".properties");
                if (propertySection != null) {
                    for (String propertyName : propertySection.getKeys(false)) {
                        NpcMobProperty property = NpcMobProperty.valueOf(propertyName);
                        if (!propertySection.isString(propertyName) || !property.supports(type)
                                || !property.valid(propertySection.getString(propertyName))) {
                            throw new IllegalArgumentException("invalid mob property: " + propertyName);
                        }
                        properties.put(property, propertySection.getString(propertyName));
                    }
                } else if (section.contains(key + ".properties")) {
                    throw new IllegalArgumentException("properties must be a section");
                }
                if (section.contains(key + ".waypoints")) {
                    List<?> saved = section.getList(key + ".waypoints");
                    if (saved == null || saved.size() > 128) {
                        throw new IllegalArgumentException("invalid waypoints");
                    }
                    for (Object point : saved) {
                        Location waypoint;
                        int delay = 0;
                        List<Integer> links = List.of();
                        if (point instanceof Location legacy) {
                            waypoint = legacy;
                        } else if (point instanceof Map<?, ?> values
                                && values.get("location") instanceof Location savedLocation
                                && values.get("delay") instanceof Integer savedDelay
                                && (values.size() == 2 || values.size() == 3 && values.containsKey("links"))) {
                            waypoint = savedLocation;
                            delay = savedDelay;
                            if (values.containsKey("links")) {
                                if (!(values.get("links") instanceof List<?> savedLinks) || savedLinks.size() > 127
                                        || savedLinks.stream().anyMatch(link -> !(link instanceof Integer))) {
                                    throw new IllegalArgumentException("invalid guided waypoint links");
                                }
                                links = savedLinks.stream().map(Integer.class::cast).toList();
                            }
                        } else {
                            throw new IllegalArgumentException("invalid waypoint");
                        }
                        if (waypoint.getWorld() == null
                                || location == null || !waypoint.getWorld().equals(location.getWorld())) {
                            throw new IllegalArgumentException("invalid waypoint location or world");
                        }
                        waypoint.checkFinite();
                        waypoints.add(new NpcDefinition.Waypoint(waypoint, delay, links));
                    }
                    NpcGuideGraph.validate(waypoints);
                }
                if ((type != EntityType.PLAYER && (!type.isAlive() || !type.isSpawnable()))
                        || name == null || name.isBlank() || displayName == null
                        || location == null || location.getWorld() == null
                        || (!skinName.isEmpty()
                            && (type != EntityType.PLAYER || !NpcDefinition.validSkinName(skinName)))
                        || (!skinTexture.isEmpty() && (type != EntityType.PLAYER
                            || !skinTexture.matches("[a-z0-9_-]{1,64}")))
                        || (!skinName.isEmpty() && !skinTexture.isEmpty())
                        || (!skinUuidValue.isEmpty() && (skinUuid == null || type != EntityType.PLAYER
                            || !skinName.isEmpty() || !skinTexture.isEmpty()))
                        || (signedSkin != null && (type != EntityType.PLAYER
                            || !skinName.isEmpty() || !skinTexture.isEmpty() || skinUuid != null
                            || !SkinSources.validSignedSkin(skinValue, skinSignature)))
                        || (viewerSkin && type != EntityType.PLAYER)
                        || (age != null && !NpcDefinition.supportsAge(type))
                        || (!waypoints.isEmpty() && !NpcDefinition.supportsNavigation(type))
                        || (wander != null && (!NpcDefinition.supportsNavigation(type) || !wander.contains(location)))) {
                    throw new IllegalArgumentException("invalid NPC fields or unavailable world");
                }
                definitions.put(id, new NpcDefinition(id, type, name, location, command, hologramText,
                        skinName, displayName, nameVisible, lookMode, equipment, skinTexture, slimSkin,
                        skinUuid, signedSkin, age, waypoints, reverseRoute, spawned, flags, wander, properties,
                        targetServer, viewerSkin));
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
            yaml.set(path + ".spawned", npc.spawned());
            npc.flags().forEach((flag, value) -> yaml.set(path + ".flags." + flag.name(), value));
            npc.properties().forEach((property, value) -> yaml.set(path + ".properties." + property.name(), value));
            yaml.set(path + ".location", npc.location());
            yaml.set(path + ".click-command", npc.clickCommand());
            if (!npc.targetServer().isEmpty()) {
                yaml.set(path + ".target-server", npc.targetServer());
            }
            yaml.set(path + ".hologram-text", npc.hologramText());
            yaml.set(path + ".skin-name", npc.skinName());
            if (npc.skinUuid() != null) {
                yaml.set(path + ".skin-uuid", npc.skinUuid().toString());
            }
            if (npc.signedSkin() != null) {
                yaml.set(path + ".skin-value", npc.signedSkin().value());
                yaml.set(path + ".skin-signature", npc.signedSkin().signature());
            }
            if (npc.ageSettings() != null) {
                yaml.set(path + ".age.ticks", npc.ageSettings().age());
                yaml.set(path + ".age.locked", npc.ageSettings().locked());
            }
            if (!npc.waypoints().isEmpty()) {
                yaml.set(path + ".waypoints", npc.waypoints().stream()
                        .map(point -> point.links().isEmpty()
                                ? Map.of("location", point.location(), "delay", point.delayTicks())
                                : Map.of("location", point.location(), "delay", point.delayTicks(),
                                        "links", point.links())).toList());
            }
            if (npc.reverseRoute()) {
                yaml.set(path + ".route-reverse", true);
            }
            if (npc.wanderSettings() != null) {
                yaml.set(path + ".wander.anchor", npc.wanderSettings().anchor());
                yaml.set(path + ".wander.radius", npc.wanderSettings().radius());
            }
            yaml.set(path + ".display-name", npc.displayName());
            yaml.set(path + ".name-visible", npc.nameVisible());
            yaml.set(path + ".look-mode", npc.lookMode().name());
            yaml.set(path + ".skin-texture", npc.skinTexture());
            yaml.set(path + ".slim-skin", npc.slimSkin());
            if (npc.viewerSkin()) {
                yaml.set(path + ".viewer-skin", true);
            }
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
