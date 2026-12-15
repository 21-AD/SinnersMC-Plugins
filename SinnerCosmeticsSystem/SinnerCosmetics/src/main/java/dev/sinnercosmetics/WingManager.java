package dev.sinnercosmetics;

import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class WingManager extends BukkitRunnable implements Listener {
    private final SinnerCosmeticsPlugin plugin;
    private final WingDisplayMode displayMode;
    private final FollowMode followMode;
    private final NamespacedKey flightMarker;
    private final NamespacedKey previousFlight;
    private final NamespacedKey previousFlying;
    private final Map<UUID, ItemDisplay> displays = new HashMap<>();
    private final Map<UUID, ItemStack> wingItems = new HashMap<>();
    private final Map<UUID, PermissionAttachment> flightPermissions = new HashMap<>();
    private final Set<UUID> passengerFallbackWarnings = new HashSet<>();

    WingManager(SinnerCosmeticsPlugin plugin) {
        this.plugin = plugin;
        String configuredMode = plugin.getConfig().getString("wing-display.mode", "DISPLAYED");
        WingDisplayMode parsedMode;
        try {
            parsedMode = WingDisplayMode.valueOf(configuredMode == null
                ? ""
                : configuredMode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid wing-display.mode '" + configuredMode
                + "'; using DISPLAYED. Choose LAYERED or DISPLAYED.");
            parsedMode = WingDisplayMode.DISPLAYED;
        }
        displayMode = parsedMode;
        String configuredFollowMode = plugin.getConfig().getString("wing-display.follow-mode", "TELEPORT");
        FollowMode parsedFollowMode;
        try {
            parsedFollowMode = FollowMode.valueOf(configuredFollowMode == null
                ? ""
                : configuredFollowMode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid wing-display.follow-mode '" + configuredFollowMode
                + "'; using TELEPORT. Choose TELEPORT or PASSENGER.");
            parsedFollowMode = FollowMode.TELEPORT;
        }
        followMode = parsedFollowMode;
        flightMarker = new NamespacedKey(plugin, "wing-flight");
        previousFlight = new NamespacedKey(plugin, "previous-allow-flight");
        previousFlying = new NamespacedKey(plugin, "previous-flying");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        runTaskTimer(plugin, 1L, 1L);
    }

    void equip(Player player, ItemStack wings) {
        removeDisplay(player.getUniqueId());
        wingItems.put(player.getUniqueId(), wings.clone());
        if (plugin.getConfig().getBoolean("wing-display.enabled", true)) {
            spawnDisplay(player, wings);
        }
        equipFlight(player);
    }

    void equipFlight(Player player) {
        if (plugin.getConfig().getBoolean("flight.enabled", true)) {
            var data = player.getPersistentDataContainer();
            if (!data.has(flightMarker, PersistentDataType.BYTE)) {
                data.set(previousFlight, PersistentDataType.BYTE, (byte) (player.getAllowFlight() ? 1 : 0));
                data.set(previousFlying, PersistentDataType.BYTE, (byte) (player.isFlying() ? 1 : 0));
                data.set(flightMarker, PersistentDataType.BYTE, (byte) 1);
            }
            grantFlightPermission(player);
            player.setAllowFlight(true);
            if (plugin.getConfig().getBoolean("flight.auto-start", true)) {
                player.setFlying(true);
            }
        } else {
            removeFlightPermission(player.getUniqueId());
        }
    }

    void unequip(Player player) {
        removeDisplay(player.getUniqueId());
        removeFlightPermission(player.getUniqueId());
        var data = player.getPersistentDataContainer();
        if (data.has(flightMarker, PersistentDataType.BYTE)) {
            boolean allowFlight = data.getOrDefault(previousFlight, PersistentDataType.BYTE, (byte) 0) != 0;
            boolean flying = data.getOrDefault(previousFlying, PersistentDataType.BYTE, (byte) 0) != 0;
            if (!flying && player.isFlying()) {
                player.setFlying(false);
            }
            player.setAllowFlight(allowFlight);
            if (flying && allowFlight) {
                player.setFlying(true);
            }
            data.remove(flightMarker);
            data.remove(previousFlight);
            data.remove(previousFlying);
        }
    }

    void removeVisual(Player player) {
        removeDisplay(player.getUniqueId());
        removeFlightPermission(player.getUniqueId());
    }

    private void grantFlightPermission(Player player) {
        String permission = plugin.getConfig().getString("flight.permission", "essentials.fly");
        if (permission == null || permission.isBlank()) {
            return;
        }
        PermissionAttachment attachment = flightPermissions.computeIfAbsent(
            player.getUniqueId(), ignored -> player.addAttachment(plugin));
        attachment.setPermission(permission, true);
    }

    private void removeFlightPermission(UUID playerId) {
        PermissionAttachment attachment = flightPermissions.remove(playerId);
        if (attachment != null) {
            attachment.remove();
        }
    }

    private void spawnDisplay(Player player, ItemStack wings) {
        Location spawnLocation = followMode == FollowMode.PASSENGER
            ? player.getLocation()
            : displayLocation(player);
        spawnLocation.setYaw(player.getBodyYaw());
        spawnLocation.setPitch(0);
        ItemDisplay display = player.getWorld().spawn(spawnLocation, ItemDisplay.class, entity -> {
            entity.setItemStack(wings.clone());
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setTeleportDuration(followMode == FollowMode.PASSENGER ? 0 : 1);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setPersistent(false);
            entity.setSilent(true);
        });
        displays.put(player.getUniqueId(), display);
        if (followMode == FollowMode.PASSENGER && !attachPassenger(player, display)) {
            warnPassengerFallback(player);
        }
    }

    private boolean attachPassenger(Player player, ItemDisplay display) {
        if (display.getVehicle() == player) {
            return true;
        }
        if (!player.getPassengers().isEmpty() || !player.addPassenger(display)) {
            return false;
        }
        display.setRotation(player.getBodyYaw(), 0);
        plugin.getServer().getScheduler().runTask(plugin, () -> applyPassengerOffset(player, display));
        passengerFallbackWarnings.remove(player.getUniqueId());
        return true;
    }

    private void synchronizePassengerYaw(Player player, ItemDisplay display) {
        float yawDifference = Math.abs(player.getBodyYaw() - display.getYaw());
        if (yawDifference > 180) {
            yawDifference = 360 - yawDifference;
        }
        if (yawDifference > 0.1f || Math.abs(display.getPitch()) > 0.1f) {
            display.setRotation(player.getBodyYaw(), 0);
        }
    }

    private void applyPassengerOffset(Player player, ItemDisplay display) {
        if (!player.isOnline() || !display.isValid() || display.getVehicle() != player) {
            return;
        }
        Location target = displayLocation(player);
        Vector offset = target.toVector().subtract(display.getLocation().toVector());
        double yaw = Math.toRadians(display.getYaw());
        double localX = offset.getX() * Math.cos(yaw) + offset.getZ() * Math.sin(yaw);
        double localZ = -offset.getX() * Math.sin(yaw) + offset.getZ() * Math.cos(yaw);
        Transformation current = display.getTransformation();
        display.setTransformation(new Transformation(
            new Vector3f((float) localX, (float) offset.getY(), (float) localZ),
            current.getLeftRotation(),
            current.getScale(),
            current.getRightRotation()
        ));
    }

    private void warnPassengerFallback(Player player) {
        if (passengerFallbackWarnings.add(player.getUniqueId())) {
            plugin.getLogger().warning("Could not attach the wing display to " + player.getName()
                + " as a passenger (the player may already have passengers); using teleport following instead.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrossWorldTeleport(PlayerTeleportEvent event) {
        if (followMode != FollowMode.PASSENGER || event.getTo() == null
            || event.getFrom().getWorld().equals(event.getTo().getWorld())) {
            return;
        }
        ItemDisplay display = displays.get(event.getPlayer().getUniqueId());
        if (display != null && display.getVehicle() == event.getPlayer()) {
            event.getPlayer().removePassenger(display);
        }
    }

    private Location displayLocation(Player player) {
        Location location = player.getLocation();
        location.setYaw(player.getBodyYaw());
        location.setPitch(0);
        Vector direction = location.getDirection().setY(0);
        if (direction.lengthSquared() < 0.0001) {
            direction = new Vector(0, 0, 1);
        } else {
            direction.normalize();
        }
        String behindPath = displayMode == WingDisplayMode.LAYERED
            ? "wing-display.layered.behind"
            : "wing-display.behind";
        double defaultBehind = displayMode == WingDisplayMode.LAYERED ? 0.22 : 0.3;
        double behind = plugin.getConfig().getDouble(behindPath, defaultBehind);
        double height = plugin.getConfig().getDouble("wing-display.height", 1.0);
        return location.add(direction.multiply(-behind)).add(0, height, 0);
    }

    private enum WingDisplayMode {
        LAYERED,
        DISPLAYED
    }

    private enum FollowMode {
        TELEPORT,
        PASSENGER
    }

    private void removeDisplay(UUID playerId) {
        ItemDisplay display = displays.remove(playerId);
        if (display != null && display.isValid()) {
            display.remove();
        }
        wingItems.remove(playerId);
        passengerFallbackWarnings.remove(playerId);
    }

    @Override
    public void run() {
        for (Map.Entry<UUID, ItemDisplay> entry : Map.copyOf(displays).entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            ItemDisplay display = entry.getValue();
            if (player == null || !player.isOnline()) {
                removeDisplay(entry.getKey());
                continue;
            }
            if (!display.isValid() || !display.getWorld().equals(player.getWorld())) {
                ItemStack wings = wingItems.get(entry.getKey());
                removeDisplay(entry.getKey());
                if (wings != null) {
                    wingItems.put(entry.getKey(), wings);
                    spawnDisplay(player, wings);
                }
                continue;
            }
            if (followMode == FollowMode.PASSENGER) {
                if (display.getVehicle() == player) {
                    synchronizePassengerYaw(player, display);
                    applyPassengerOffset(player, display);
                    continue;
                }
                if (attachPassenger(player, display)) {
                    continue;
                }
                warnPassengerFallback(player);
            }
            Location location = displayLocation(player);
            display.teleport(location);
        }
    }

    void close() {
        cancel();
        HandlerList.unregisterAll(this);
        for (Player player : Bukkit.getOnlinePlayers()) {
            unequip(player);
        }
        for (UUID playerId : Map.copyOf(displays).keySet()) {
            removeDisplay(playerId);
        }
    }
}
