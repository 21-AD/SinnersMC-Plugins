package dev.sinnernpc;

import java.util.Map;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Bogged;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Sittable;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Steerable;
import org.bukkit.entity.Strider;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Bat;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Goat;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Ocelot;
import org.bukkit.entity.PolarBear;
import org.bukkit.entity.Turtle;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public record NpcDefinition(UUID id, EntityType type, String name, Location location, String clickCommand,
                            String hologramText, String skinName, String displayName, boolean nameVisible,
                            LookMode lookMode, Map<EquipmentSlot, ItemStack> equipment,
                            String skinTexture, boolean slimSkin, UUID skinUuid, SignedSkin signedSkin,
                            AgeSettings ageSettings, List<Waypoint> waypoints, boolean reverseRoute,
                            boolean spawned, Map<Flag, Boolean> flags, WanderSettings wanderSettings,
                            Map<NpcMobProperty, String> properties, String targetServer, boolean viewerSkin) {
    public record SignedSkin(String value, String signature) {
    }

    public record AgeSettings(int age, boolean locked) {
    }

    public record WanderSettings(Location anchor, int radius) {
        public WanderSettings {
            if (anchor == null || anchor.getWorld() == null || radius < 1 || radius > 32) {
                throw new IllegalArgumentException("Invalid wander settings");
            }
            anchor.checkFinite();
            anchor = anchor.clone();
        }

        public boolean contains(Location point) {
            if (point == null || !anchor.getWorld().equals(point.getWorld())) {
                return false;
            }
            double x = point.getX() - anchor.getX();
            double z = point.getZ() - anchor.getZ();
            return x * x + z * z <= (double) radius * radius;
        }
    }

    public record Waypoint(Location location, int delayTicks, List<Integer> links) {
        public Waypoint {
            if (location == null || delayTicks < 0 || delayTicks > 1_728_000) {
                throw new IllegalArgumentException("Invalid waypoint");
            }
            links = List.copyOf(links);
        }

        public Waypoint(Location location, int delayTicks) {
            this(location, delayTicks, List.of());
        }

        public Waypoint withLinks(List<Integer> values) {
            return new Waypoint(location, delayTicks, values);
        }
    }

    public enum LookMode {
        OFF, NEAR, FAR
    }

    public enum Flag {
        GLOWING, SILENT, COLLIDABLE, RIDABLE, STEERABLE, GRAVITY, GUIDE_ONLY,
        SITTING(Sittable.class), SHEARED(Sheep.class), POWERED(Creeper.class),
        CHESTED(ChestedHorse.class), ANGRY(Wolf.class), SADDLED(Steerable.class),
        SHIVERING(Strider.class), NECTAR(Bee.class), STUNG(Bee.class),
        GOAT_LEFT_HORN(Goat.class), GOAT_RIGHT_HORN(Goat.class), GOAT_SCREAMING(Goat.class),
        TURTLE_HAS_EGG(Turtle.class), OCELOT_TRUSTING(Ocelot.class), BAT_AWAKE(Bat.class),
        FOX_CROUCHING(Fox.class), FOX_SLEEPING(Fox.class), POLAR_BEAR_STANDING(PolarBear.class),
        ZOMBIE_ARMS_RAISED(Zombie.class), HOGLIN_ZOMBIFICATION_IMMUNE(Hoglin.class),
        HOGLIN_HUNTABLE(Hoglin.class), ARMOR_STAND_VISIBLE(ArmorStand.class),
        ARMOR_STAND_ARMS(ArmorStand.class), ARMOR_STAND_BASEPLATE(ArmorStand.class),
        ARMOR_STAND_SMALL(ArmorStand.class), ARMOR_STAND_MARKER(ArmorStand.class);

        private final Class<?> requiredType;

        Flag() {
            this.requiredType = null;
        }

        Flag(Class<?> requiredType) {
            this.requiredType = requiredType;
        }

        public boolean supports(EntityType type) {
            return requiredType == null
                    || type.getEntityClass() != null && (requiredType.isAssignableFrom(type.getEntityClass())
                        || this == SHEARED && Bogged.class.isAssignableFrom(type.getEntityClass()));
        }
    }

    public NpcDefinition {
        equipment = Map.copyOf(equipment);
        waypoints = List.copyOf(waypoints);
        flags = Map.copyOf(flags);
        properties = Map.copyOf(properties);
    }

    public NpcDefinition(UUID id, EntityType type, String name, Location location, String clickCommand,
                         String hologramText, String skinName) {
        this(id, type, name, location, clickCommand, hologramText, skinName, name, true,
                LookMode.OFF, Map.of(), "", false, null, null, null, List.of(), false, true, Map.of(), null, Map.of(), "", false);
    }

    public static boolean validSkinName(String name) {
        return name.matches("[A-Za-z0-9_]{1,16}");
    }

    public static boolean supportsAge(EntityType type) {
        return type.getEntityClass() != null && Ageable.class.isAssignableFrom(type.getEntityClass());
    }

    public static boolean supportsNavigation(EntityType type) {
        return type == EntityType.PLAYER
                || type.getEntityClass() != null && Mob.class.isAssignableFrom(type.getEntityClass());
    }

    public NpcDefinition withAction(String action) {
        return new NpcDefinition(id, type, name, location, action, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withName(String selectionName) {
        return new NpcDefinition(id, type, selectionName, location, clickCommand, hologramText, skinName,
                displayName, nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withHologram(String text) {
        return new NpcDefinition(id, type, name, location, clickCommand, text, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withSkin(String username, String texture, boolean slim) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, username, displayName,
                nameVisible, lookMode, equipment, texture, slim, null, null, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, false);
    }

    public NpcDefinition withSkinUuid(UUID uuid) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, "", displayName,
                nameVisible, lookMode, equipment, "", false, uuid, null, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, false);
    }

    public NpcDefinition withSignedSkin(String value, String signature) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, "", displayName,
                nameVisible, lookMode, equipment, "", false, null, new SignedSkin(value, signature), ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, false);
    }

    public NpcDefinition withDisplay(String display, boolean visible) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, display,
                visible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withLook(LookMode mode) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, mode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withEquipment(Map<EquipmentSlot, ItemStack> items) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, items, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withAge(AgeSettings age) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, age, waypoints, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withWaypoints(List<Waypoint> points) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, points, reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withRouteReverse(boolean reverse) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints, reverse, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withSpawned(boolean shouldSpawn) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, shouldSpawn, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withLocation(Location spawnLocation) {
        return new NpcDefinition(id, type, name, spawnLocation, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withType(EntityType entityType) {
        return new NpcDefinition(id, entityType, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withFlags(Map<Flag, Boolean> values) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, values, wanderSettings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withWander(WanderSettings settings) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, settings, properties, targetServer, viewerSkin);
    }

    public NpcDefinition withProperties(Map<NpcMobProperty, String> values) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, wanderSettings, values, targetServer, viewerSkin);
    }

    public NpcDefinition withTargetServer(String server) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, wanderSettings, properties, server, viewerSkin);
    }

    public NpcDefinition withViewerSkin(boolean enabled) {
        return new NpcDefinition(id, type, name, location, clickCommand, hologramText, skinName, displayName,
                nameVisible, lookMode, equipment, skinTexture, slimSkin, skinUuid, signedSkin, ageSettings, waypoints,
                reverseRoute, spawned, flags, wanderSettings, properties, targetServer, enabled);
    }

    public NpcDefinition copy(UUID newId, String selectionName) {
        Map<EquipmentSlot, ItemStack> copiedEquipment = new LinkedHashMap<>();
        equipment.forEach((slot, item) -> copiedEquipment.put(slot, item.clone()));
        List<Waypoint> copiedWaypoints = waypoints.stream()
                .map(point -> new Waypoint(point.location().clone(), point.delayTicks(), point.links())).toList();
        String copiedDisplay = displayName.equals(name) ? selectionName : displayName;
        return new NpcDefinition(newId, type, selectionName, location.clone(), clickCommand, hologramText, skinName,
                copiedDisplay, nameVisible, lookMode, copiedEquipment, skinTexture, slimSkin, skinUuid, signedSkin,
                ageSettings, copiedWaypoints, reverseRoute, spawned, flags, wanderSettings == null ? null
                        : new WanderSettings(wanderSettings.anchor(), wanderSettings.radius()), properties, targetServer, viewerSkin);
    }
}
