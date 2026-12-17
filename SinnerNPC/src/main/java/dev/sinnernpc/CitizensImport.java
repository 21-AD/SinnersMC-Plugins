package dev.sinnernpc;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

final class CitizensImport {
    record Plan(List<NpcDefinition> entries, List<String> report, int skipped) {
    }

    private CitizensImport() {
    }

    static Plan plan(byte[] source, Map<UUID, NpcDefinition> existing, Function<String, World> worlds)
            throws InvalidConfigurationException {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(source)).toString();
        } catch (CharacterCodingException exception) {
            throw new InvalidConfigurationException("Citizens save is not valid UTF-8", exception);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        ConfigurationSection root = yaml.getConfigurationSection("npc");
        if (root == null) {
            throw new InvalidConfigurationException("Citizens save must contain an npc section");
        }
        Map<UUID, NpcDefinition> reserved = new LinkedHashMap<>(existing);
        List<NpcDefinition> entries = new ArrayList<>();
        List<String> report = new ArrayList<>();
        report.add("Citizens import plan. This is not a full behavioral migration.");
        report.add("All original fields remain in the original file and, on import, the byte-for-byte backup.");
        int skipped = 0;
        for (String key : root.getKeys(false)) {
            ConfigurationSection npc = root.getConfigurationSection(key);
            List<String> notes = new ArrayList<>();
            try {
                if (!key.matches("[0-9]+") || npc == null) {
                    throw new IllegalArgumentException("Invalid numeric Citizens ID or NPC section");
                }
                String name = npc.getString("name");
                ConfigurationSection traits = npc.getConfigurationSection("traits");
                if (name == null || name.isBlank() || traits == null) {
                    throw new IllegalArgumentException("Missing name or traits");
                }
                if (!traits.isBoolean("spawned")) {
                    throw new IllegalArgumentException("NPC spawn state is unavailable");
                }
                String typeName = traits.getString("type");
                if (typeName == null) {
                    throw new IllegalArgumentException("Missing entity type");
                }
                EntityType type = EntityType.valueOf(typeName.toUpperCase(Locale.ROOT));
                if (type != EntityType.PLAYER && (!type.isAlive() || !type.isSpawnable())) {
                    throw new IllegalArgumentException("Unsupported entity type: " + typeName);
                }
                ConfigurationSection position = traits.getConfigurationSection("location");
                if (position == null || position.getString("world") == null) {
                    throw new IllegalArgumentException("Missing location or world");
                }
                World world = worlds.apply(position.getString("world"));
                if (world == null) {
                    throw new IllegalArgumentException("World is not loaded: " + position.getString("world"));
                }
                double x = number(position, "x", false);
                double y = number(position, "y", false);
                double z = number(position, "z", false);
                float yaw = (float) number(position, "yaw", true);
                float pitch = (float) number(position, "pitch", true);
                if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
                    throw new IllegalArgumentException("Invalid rotation");
                }
                String originalUuid = npc.getString("uuid", "");
                UUID id = originalUuid.isEmpty()
                        ? UUID.nameUUIDFromBytes(("SinnerNPC:citizens:" + key).getBytes(StandardCharsets.UTF_8))
                        : SkinSources.playerUuid(originalUuid);
                if (id == null) {
                    throw new IllegalArgumentException("Invalid Citizens UUID");
                }
                if (reserved.containsKey(id)) {
                    throw new IllegalArgumentException("NPC UUID already exists in SinnerNPC; nothing overwritten");
                }
                String selection = uniqueName(name, key, reserved);
                if (!selection.equals(name)) {
                    notes.add("Selection name changed to avoid a duplicate; display name retained.");
                }
                NpcDefinition definition = new NpcDefinition(id, type, selection,
                        new Location(world, x, y, z, yaw, pitch), "", "", "")
                        .withDisplay(name, true).withSpawned(traits.getBoolean("spawned"));
                definition = metadata(definition, npc, notes);
                if (!definition.spawned()) {
                    notes.add("Imported in the despawned state.");
                }
                definition = skin(definition, traits, notes);
                definition = look(definition, traits, notes);
                definition = equipment(definition, traits, notes);
                definition = age(definition, traits, notes);
                definition = waypoints(definition, traits, worlds, notes);
                definition = sheep(definition, traits, notes);
                definition = booleanTrait(definition, traits, notes, "battrait", EntityType.BAT,
                        Map.of("awake", NpcDefinition.Flag.BAT_AWAKE), Set.of());
                definition = booleanTrait(definition, traits, notes, "armorstandtrait", EntityType.ARMOR_STAND,
                        Map.of("gravity", NpcDefinition.Flag.GRAVITY, "hasarms", NpcDefinition.Flag.ARMOR_STAND_ARMS,
                                "hasbaseplate", NpcDefinition.Flag.ARMOR_STAND_BASEPLATE,
                                "marker", NpcDefinition.Flag.ARMOR_STAND_MARKER,
                                "small", NpcDefinition.Flag.ARMOR_STAND_SMALL,
                                "visible", NpcDefinition.Flag.ARMOR_STAND_VISIBLE),
                        Set.of("body", "head", "leftArm", "rightArm", "leftLeg", "rightLeg"));
                definition = armorStandPoses(definition, traits, notes);
                Set<String> handled = Set.of("type", "location", "spawned", "skintrait", "lookclose", "equipment",
                        "age", "waypoints", "sheeptrait", "battrait", "armorstandtrait");
                List<String> remaining = traits.getKeys(false).stream().filter(field -> !handled.contains(field)).toList();
                if (!remaining.isEmpty()) {
                    notes.add("Traits not applied: " + String.join(", ", remaining));
                }
                List<String> rootFields = npc.getKeys(false).stream()
                        .filter(field -> !Set.of("name", "uuid", "traits", "metadata").contains(field)).toList();
                if (!rootFields.isEmpty()) {
                    notes.add("Other NPC fields not applied: " + String.join(", ", rootFields));
                }
                if (position.getKeys(false).stream().anyMatch(field ->
                        !Set.of("world", "x", "y", "z", "yaw", "pitch").contains(field))) {
                    notes.add("Additional location fields were not applied.");
                }
                if (!position.contains("yaw") || !position.contains("pitch")) {
                    notes.add("Missing orientation values were set to zero.");
                }
                notes.add("Name formatting, protection, visibility and behavior may differ from Citizens.");
                entries.add(definition);
                reserved.put(id, definition);
                report.add("NPC " + key + " -> " + id + " (selection: " + selection + ")");
                notes.forEach(note -> report.add("  - " + note));
            } catch (IllegalArgumentException exception) {
                skipped++;
                report.add("NPC " + key + " skipped: " + exception.getMessage());
            }
        }
        return new Plan(List.copyOf(entries), List.copyOf(report), skipped);
    }

    private static double number(ConfigurationSection section, String key, boolean optional) {
        Object value = section.get(key);
        if (value == null && optional) {
            return 0;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Missing or invalid location field: " + key, exception);
        }
        if (!Double.isFinite(parsed)) {
            throw new IllegalArgumentException("Non-finite location field: " + key);
        }
        return parsed;
    }

    private static String uniqueName(String name, String id, Map<UUID, NpcDefinition> reserved) {
        String candidate = name;
        int suffix = 1;
        while (containsName(candidate, reserved)) {
            candidate = name + " (citizens-" + id + (suffix == 1 ? "" : "-" + suffix) + ")";
            suffix++;
        }
        return candidate;
    }

    private static boolean containsName(String name, Map<UUID, NpcDefinition> reserved) {
        return reserved.values().stream().anyMatch(npc -> npc.name().equalsIgnoreCase(name));
    }

    private static NpcDefinition skin(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        ConfigurationSection skin = traits.getConfigurationSection("skintrait");
        if (skin == null) {
            if (traits.contains("skintrait")) {
                notes.add("Skin trait could not be interpreted.");
            }
            return npc;
        }
        if (npc.type() != EntityType.PLAYER) {
            notes.add("Skin trait was not applied to this non-player NPC.");
            return npc;
        }
        String value = skin.getString("textureRaw", "");
        String signature = skin.getString("signature", "");
        String name = skin.getString("skinName", "");
        boolean update = skin.getBoolean("updateSkins", false);
        NpcDefinition changed = npc;
        if (!update && SkinSources.validSignedSkin(value, signature)) {
            changed = npc.withSignedSkin(value, signature);
        } else if ((update || (value.isEmpty() && signature.isEmpty())) && NpcDefinition.validSkinName(name)) {
            changed = npc.withSkin(name, "", false);
        } else if (!value.isEmpty() || !signature.isEmpty() || !name.isEmpty()) {
            notes.add("Skin data could not be applied; original data is retained in the backup.");
        }
        notes.add("Other skin options, including update and resource-pack settings, were not fully migrated.");
        return changed;
    }

    private static NpcDefinition metadata(NpcDefinition npc, ConfigurationSection source, List<String> notes) {
        ConfigurationSection metadata = source.getConfigurationSection("metadata");
        if (metadata == null) {
            if (source.contains("metadata")) {
                notes.add("Metadata could not be interpreted.");
            }
            return npc;
        }
        NpcDefinition changed = npc;
        if (metadata.isBoolean("nameplate-visible")) {
            changed = npc.withDisplay(npc.displayName(), metadata.getBoolean("nameplate-visible"));
            notes.add("Boolean nameplate visibility imported from metadata.");
        }
        Map<String, NpcDefinition.Flag> supported = Map.of("glowing", NpcDefinition.Flag.GLOWING,
                "silent-sounds", NpcDefinition.Flag.SILENT, "collidable", NpcDefinition.Flag.COLLIDABLE);
        Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>();
        supported.forEach((key, flag) -> {
            if (metadata.isBoolean(key)) {
                flags.put(flag, metadata.getBoolean(key));
            }
        });
        if (!flags.isEmpty()) {
            changed = changed.withFlags(flags);
            notes.add("Boolean glow, silence and collision flags imported where present; behavior may differ.");
        }
        List<String> remaining = metadata.getKeys(false).stream()
                .filter(key -> !(key.equals("nameplate-visible") || supported.containsKey(key))
                        || !metadata.isBoolean(key)).toList();
        if (!remaining.isEmpty()) {
            notes.add("Metadata not applied: " + String.join(", ", remaining));
        }
        return changed;
    }

    private static NpcDefinition sheep(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        if (!traits.contains("sheeptrait")) {
            return npc;
        }
        ConfigurationSection sheep = traits.getConfigurationSection("sheeptrait");
        if (sheep == null || npc.type() != EntityType.SHEEP) {
            notes.add("Sheep trait not applied: invalid data or incompatible NPC type.");
            return npc;
        }
        Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>(npc.flags());
        Map<NpcMobProperty, String> properties = new LinkedHashMap<>(npc.properties());
        if (sheep.isBoolean("sheared")) {
            flags.put(NpcDefinition.Flag.SHEARED, sheep.getBoolean("sheared"));
        } else if (sheep.contains("sheared")) {
            notes.add("Sheep sheared state was not applied: invalid value.");
        } else {
            notes.add("Sheep sheared state was not present; its Citizens default was not applied.");
        }
        if (sheep.isString("color") && NpcMobProperty.SHEEP_COLOR.valid(sheep.getString("color"))) {
            properties.put(NpcMobProperty.SHEEP_COLOR, sheep.getString("color").toLowerCase(Locale.ROOT));
        } else if (sheep.contains("color")) {
            notes.add("Sheep color was not applied: invalid value.");
        } else {
            notes.add("Sheep color was not present; its Citizens default was not applied.");
        }
        List<String> remaining = sheep.getKeys(false).stream()
                .filter(key -> !Set.of("sheared", "color").contains(key)).toList();
        if (!remaining.isEmpty()) {
            notes.add("Sheep trait fields not applied: " + String.join(", ", remaining));
        }
        return npc.withFlags(flags).withProperties(properties);
    }

    private static NpcDefinition booleanTrait(NpcDefinition npc, ConfigurationSection traits, List<String> notes,
                                              String traitName, EntityType type,
                                              Map<String, NpcDefinition.Flag> fields, Set<String> otherHandled) {
        if (!traits.contains(traitName)) {
            return npc;
        }
        ConfigurationSection section = traits.getConfigurationSection(traitName);
        if (section == null || npc.type() != type) {
            notes.add(traitName + " not applied: invalid data or incompatible NPC type.");
            return npc;
        }
        Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>(npc.flags());
        for (String field : fields.keySet()) {
            if (section.isBoolean(field)) {
                flags.put(fields.get(field), section.getBoolean(field));
            } else if (section.contains(field)) {
                notes.add(traitName + "." + field + " not applied: invalid value.");
            } else {
                notes.add(traitName + "." + field + " not present; its Citizens default was not applied.");
            }
        }
        List<String> remaining = section.getKeys(false).stream()
                .filter(field -> !fields.containsKey(field) && !otherHandled.contains(field)).toList();
        if (!remaining.isEmpty()) {
            notes.add(traitName + " fields not applied: " + String.join(", ", remaining));
        }
        return npc.withFlags(flags);
    }

    private static NpcDefinition armorStandPoses(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        ConfigurationSection section = traits.getConfigurationSection("armorstandtrait");
        if (section == null || npc.type() != EntityType.ARMOR_STAND) {
            return npc;
        }
        Map<String, NpcMobProperty> poses = Map.of(
                "body", NpcMobProperty.ARMOR_STAND_BODY_POSE, "head", NpcMobProperty.ARMOR_STAND_HEAD_POSE,
                "leftArm", NpcMobProperty.ARMOR_STAND_LEFT_ARM_POSE,
                "rightArm", NpcMobProperty.ARMOR_STAND_RIGHT_ARM_POSE,
                "leftLeg", NpcMobProperty.ARMOR_STAND_LEFT_LEG_POSE,
                "rightLeg", NpcMobProperty.ARMOR_STAND_RIGHT_LEG_POSE);
        Map<NpcMobProperty, String> properties = new LinkedHashMap<>(npc.properties());
        poses.forEach((name, property) -> {
            if (!section.contains(name)) {
                return;
            }
            ConfigurationSection angle = section.getConfigurationSection(name);
            if (angle == null || !angle.getKeys(false).equals(Set.of("x", "y", "z"))
                    || !(angle.get("x") instanceof Number x) || !(angle.get("y") instanceof Number y)
                    || !(angle.get("z") instanceof Number z)
                    || !Double.isFinite(x.doubleValue()) || !Double.isFinite(y.doubleValue())
                    || !Double.isFinite(z.doubleValue())) {
                notes.add("armorstandtrait." + name + " pose not applied: invalid or unsupported data.");
                return;
            }
            properties.put(property, Math.toDegrees(x.doubleValue() % (2 * Math.PI)) + ","
                    + Math.toDegrees(y.doubleValue() % (2 * Math.PI)) + ","
                    + Math.toDegrees(z.doubleValue() % (2 * Math.PI)));
        });
        return npc.withProperties(properties);
    }

    private static NpcDefinition look(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        Object value = traits.get("lookclose");
        if (value == null) {
            return npc;
        }
        boolean enabled;
        double range = 5;
        if (value instanceof Boolean flag) {
            enabled = flag;
        } else if (value instanceof ConfigurationSection section && section.isBoolean("enabled")) {
            enabled = section.getBoolean("enabled");
            range = number(section, "range", true);
            if (!section.contains("range")) {
                range = 5;
            }
        } else {
            notes.add("Look-close settings could not be interpreted.");
            return npc;
        }
        if (!enabled) {
            return npc;
        }
        notes.add("Look-close is approximate; Citizens targeting and navigation options are not reproduced.");
        if (range == 5) {
            return npc.withLook(NpcDefinition.LookMode.NEAR);
        }
        if (range == 32) {
            return npc.withLook(NpcDefinition.LookMode.FAR);
        }
        notes.add("Custom look range was not applied.");
        return npc;
    }

    private static NpcDefinition equipment(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        ConfigurationSection equipment = traits.getConfigurationSection("equipment");
        if (equipment == null) {
            if (traits.contains("equipment")) {
                notes.add("Equipment could not be interpreted.");
            }
            return npc;
        }
        Map<EquipmentSlot, ItemStack> items = new LinkedHashMap<>();
        for (String name : equipment.getKeys(false)) {
            EquipmentSlot slot = switch (name.toLowerCase(Locale.ROOT)) {
                case "hand" -> EquipmentSlot.HAND;
                case "offhand", "off_hand" -> EquipmentSlot.OFF_HAND;
                case "helmet", "head" -> EquipmentSlot.HEAD;
                case "chestplate", "chest" -> EquipmentSlot.CHEST;
                case "leggings", "legs" -> EquipmentSlot.LEGS;
                case "boots", "feet" -> EquipmentSlot.FEET;
                default -> null;
            };
            ConfigurationSection item = equipment.getConfigurationSection(name);
            if (slot == null || item == null || item.getKeys(false).stream()
                    .anyMatch(field -> !Set.of("type_key", "amount").contains(field))) {
                notes.add("Equipment slot " + name + " was not applied (unsupported item data).");
                continue;
            }
            String materialName = item.getString("type_key", "");
            Material material = Material.matchMaterial(materialName);
            int amount = item.getInt("amount", 1);
            if (material == null || !material.isItem() || material.isAir() || amount < 1 || amount > 99
                    || items.containsKey(slot)) {
                notes.add("Equipment slot " + name + " was not applied (invalid item).");
                continue;
            }
            items.put(slot, new ItemStack(material, amount));
        }
        return npc.withEquipment(items);
    }

    private static NpcDefinition age(NpcDefinition npc, ConfigurationSection traits, List<String> notes) {
        if (!traits.contains("age")) {
            return npc;
        }
        ConfigurationSection age = traits.getConfigurationSection("age");
        if (age == null || !age.isInt("age") || !age.isBoolean("locked")
                || !NpcDefinition.supportsAge(npc.type())) {
            notes.add("Age settings could not be applied to this NPC.");
            return npc;
        }
        if (age.getKeys(false).stream().anyMatch(field -> !Set.of("age", "locked").contains(field))) {
            notes.add("Additional age trait settings were not applied.");
        }
        if (!age.getBoolean("locked")) {
            notes.add("Unlocked age starts again from the saved value after a chunk reload or server restart.");
        }
        return npc.withAge(new NpcDefinition.AgeSettings(age.getInt("age"), age.getBoolean("locked")));
    }

    private static NpcDefinition waypoints(NpcDefinition npc, ConfigurationSection traits,
                                            Function<String, World> worlds, List<String> notes) {
        if (!traits.contains("waypoints")) {
            return npc;
        }
        try {
            ConfigurationSection route = traits.getConfigurationSection("waypoints");
            if (route != null && NpcDefinition.supportsNavigation(npc.type())
                    && "guided".equalsIgnoreCase(route.getString("provider", ""))) {
                return guidedWaypoints(npc, route, worlds, notes);
            }
            if (route == null || !NpcDefinition.supportsNavigation(npc.type())
                    || !"linear".equalsIgnoreCase(route.getString("provider", ""))
                    || route.getKeys(false).stream().anyMatch(key -> !Set.of("provider", "linear").contains(key))) {
                throw new IllegalArgumentException("unsupported provider or route settings");
            }
            ConfigurationSection linear = route.getConfigurationSection("linear");
            if (linear == null || linear.getKeys(false).stream()
                    .anyMatch(key -> !Set.of("points", "cycle", "pathfind", "cachePaths").contains(key))
                    || linear.contains("cycle") && !linear.isBoolean("cycle")
                    || linear.contains("pathfind") && !linear.isBoolean("pathfind")
                    || linear.contains("cachePaths") && !linear.isBoolean("cachePaths")
                    || !linear.getBoolean("pathfind", true)) {
                throw new IllegalArgumentException("unsupported linear route settings");
            }
            ConfigurationSection points = linear.getConfigurationSection("points");
            if (points == null || points.getKeys(false).isEmpty()) {
                throw new IllegalArgumentException("missing points or more than 128 points");
            }
            List<NpcDefinition.Waypoint> locations = readWaypointPoints(points, npc, worlds);
            notes.add("Linear waypoint route imported approximately; pathfinding and arrival behavior may differ.");
            return npc.withWaypoints(locations).withRouteReverse(linear.getBoolean("cycle", false));
        } catch (IllegalArgumentException exception) {
            notes.add("Waypoint route not applied: " + exception.getMessage());
            return npc;
        }
    }

    private static NpcDefinition guidedWaypoints(NpcDefinition npc, ConfigurationSection route,
                                                   Function<String, World> worlds, List<String> notes) {
        if (route.getKeys(false).stream().anyMatch(key -> !Set.of("provider", "guided").contains(key))) {
            throw new IllegalArgumentException("unsupported guided route settings");
        }
        ConfigurationSection guided = route.getConfigurationSection("guided");
        if (guided == null || guided.getKeys(false).stream().anyMatch(key -> !Set.of("destinations", "guides",
                "availablewaypoints", "helperwaypoints", "distance").contains(key))
                || guided.contains("destinations") && guided.contains("availablewaypoints")
                || guided.contains("guides") && guided.contains("helperwaypoints")) {
            throw new IllegalArgumentException("unsupported guided provider settings");
        }
        String destinationsKey = guided.contains("availablewaypoints") ? "availablewaypoints" : "destinations";
        String guidesKey = guided.contains("helperwaypoints") ? "helperwaypoints" : "guides";
        ConfigurationSection destinationData = guided.getConfigurationSection(destinationsKey);
        ConfigurationSection guideData = guided.getConfigurationSection(guidesKey);
        if (guided.contains(destinationsKey) && destinationData == null
                || guided.contains(guidesKey) && guideData == null) {
            throw new IllegalArgumentException("invalid guided waypoint lists");
        }
        List<NpcDefinition.Waypoint> points = new ArrayList<>();
        if (destinationData != null) {
            points.addAll(readWaypointPoints(destinationData, npc, worlds));
        }
        int destinationCount = points.size();
        if (points.stream().anyMatch(point -> point.delayTicks() > 0)) {
            notes.add("Destination delays may also run at intermediate points in SinnerNPC.");
        }
        if (guideData != null) {
            for (NpcDefinition.Waypoint point : readWaypointPoints(guideData, npc, worlds)) {
                if (point.delayTicks() != 0) {
                    notes.add("Guided helper waypoint delay was omitted; Citizens only runs destination triggers.");
                }
                points.add(new NpcDefinition.Waypoint(point.location(), 0));
            }
        }
        if (points.isEmpty() || points.size() > 128) {
            throw new IllegalArgumentException("missing points or more than 128 points");
        }
        Set<String> occupiedBlocks = new java.util.HashSet<>();
        for (NpcDefinition.Waypoint point : points) {
            Location location = point.location();
            if (!occupiedBlocks.add(location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ())) {
                throw new IllegalArgumentException("multiple guided waypoints occupy the same block");
            }
        }
        if (guided.contains("distance")) {
            double distance = number(guided, "distance", false);
            if (distance <= 0 || !Float.isFinite((float) distance) || (float) distance <= 0) {
                throw new IllegalArgumentException("invalid guided distance");
            }
            double limit = (double) (float) distance * (float) distance;
            List<List<Integer>> links = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                links.add(new ArrayList<>());
            }
            for (int first = 0; first < points.size(); first++) {
                Location a = points.get(first).location();
                for (int second = first + 1; second < points.size(); second++) {
                    Location b = points.get(second).location();
                    double x = (double) a.getBlockX() - b.getBlockX();
                    double y = (double) a.getBlockY() - b.getBlockY();
                    double z = (double) a.getBlockZ() - b.getBlockZ();
                    if (x * x + y * y + z * z <= limit) {
                        links.get(first).add(second);
                        links.get(second).add(first);
                    }
                }
            }
            for (int i = 0; i < points.size(); i++) {
                points.set(i, points.get(i).withLinks(links.get(i)));
            }
            notes.add("Guided links approximated from the explicit distance; path selection may differ.");
        } else {
            notes.add("Guided links not created: Citizens used its navigator's default distance. Link points manually.");
        }
        notes.add("Guided points imported for manual /snpc guide go; random destination selection is not migrated.");
        notes.add(destinationCount == 0 ? "No guided destinations were present; all imported points are helpers."
                : "Imported guided destinations are points 1-" + destinationCount
                    + "; remaining points are helpers.");
        notes.add("Automatic linear patrol is disabled.");
        Map<NpcDefinition.Flag, Boolean> flags = new LinkedHashMap<>(npc.flags());
        flags.put(NpcDefinition.Flag.GUIDE_ONLY, true);
        return npc.withWaypoints(points).withFlags(flags);
    }

    private static List<NpcDefinition.Waypoint> readWaypointPoints(ConfigurationSection points, NpcDefinition npc,
                                                                   Function<String, World> worlds) {
        if (points.getKeys(false).size() > 128) {
            throw new IllegalArgumentException("more than 128 points");
        }
        List<String> keys = new ArrayList<>(points.getKeys(false));
        if (keys.stream().anyMatch(key -> !key.matches("[0-9]+"))) {
            throw new IllegalArgumentException("invalid waypoint index");
        }
        keys.forEach(Integer::parseInt);
        keys.sort(java.util.Comparator.comparingInt(Integer::parseInt));
        List<NpcDefinition.Waypoint> locations = new ArrayList<>();
        for (String key : keys) {
            ConfigurationSection point = points.getConfigurationSection(key);
            if (point == null || point.getKeys(false).stream()
                    .anyMatch(field -> !Set.of("location", "delay", "triggers").contains(field))
                    || point.contains("delay") && (!point.isInt("delay") || point.getInt("delay") != 0)) {
                throw new IllegalArgumentException("waypoint triggers, delay or other settings are unsupported");
            }
            ConfigurationSection position = point.getConfigurationSection("location");
            if (position == null || position.getString("world") == null
                    || position.getKeys(false).stream()
                            .anyMatch(field -> !Set.of("world", "x", "y", "z", "yaw", "pitch").contains(field))) {
                throw new IllegalArgumentException("invalid waypoint location");
            }
            World world = worlds.apply(position.getString("world"));
            if (world == null || !world.equals(npc.location().getWorld())) {
                throw new IllegalArgumentException("waypoints must be in the NPC's loaded world");
            }
            float yaw = (float) number(position, "yaw", true);
            float pitch = (float) number(position, "pitch", true);
            if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
                throw new IllegalArgumentException("invalid waypoint rotation");
            }
            Location destination = new Location(world, number(position, "x", false), number(position, "y", false),
                    number(position, "z", false), yaw, pitch);
            locations.add(new NpcDefinition.Waypoint(destination, waypointDelay(point)));
        }
        return locations;
    }

    private static int waypointDelay(ConfigurationSection point) {
        if (!point.contains("triggers")) {
            return 0;
        }
        ConfigurationSection triggers = point.getConfigurationSection("triggers");
        if (triggers == null) {
            throw new IllegalArgumentException("unsupported waypoint triggers");
        }
        long delay = 0;
        for (String key : triggers.getKeys(false)) {
            ConfigurationSection trigger = triggers.getConfigurationSection(key);
            if (!key.matches("[0-9]+") || trigger == null || !"delay".equals(trigger.getString("type"))
                    || trigger.getKeys(false).stream().anyMatch(field -> !Set.of("type", "delay").contains(field))
                    || trigger.contains("delay") && !trigger.isInt("delay") || trigger.getInt("delay", 0) < 0) {
                throw new IllegalArgumentException("unsupported waypoint trigger");
            }
            delay += trigger.getInt("delay", 0);
            if (delay > 1_728_000) {
                throw new IllegalArgumentException("waypoint delay exceeds 24 hours");
            }
        }
        return (int) delay;
    }
}
