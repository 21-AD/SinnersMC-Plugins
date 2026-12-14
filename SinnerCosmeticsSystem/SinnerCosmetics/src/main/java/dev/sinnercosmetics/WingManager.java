package dev.sinnercosmetics;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class WingManager extends BukkitRunnable {
    private final SinnerCosmeticsPlugin plugin;
    private final WingDisplayMode displayMode;
    private final NamespacedKey flightMarker;
    private final NamespacedKey previousFlight;
    private final NamespacedKey previousFlying;
    private final Map<UUID, ItemDisplay> displays = new HashMap<>();
    private final Map<UUID, ItemStack> wingItems = new HashMap<>();
    private final Map<UUID, PermissionAttachment> flightPermissions = new HashMap<>();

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
        flightMarker = new NamespacedKey(plugin, "wing-flight");
        previousFlight = new NamespacedKey(plugin, "previous-allow-flight");
        previousFlying = new NamespacedKey(plugin, "previous-flying");
        runTaskTimer(plugin, 1L, 1L);
    }

    void equip(Player player, ItemStack wings) {
        removeDisplay(player.getUniqueId());
        wingItems.put(player.getUniqueId(), wings.clone());
        if (plugin.getConfig().getBoolean("wing-display.enabled", true)) {
            spawnDisplay(player, wings);
        }
        if (plugin.getConfig().getBoolean("flight.enabled", true)) {
            var data = player.getPersistentDataContainer();
            if (!data.has(flightMarker, PersistentDataType.BYTE)) {
                data.set(previousFlight, PersistentDataType.BYTE, (byte) (player.getAllowFlight() ? 1 : 0));
                data.set(previousFlying, PersistentDataType.BYTE, (byte) (player.isFlying() ? 1 : 0));
                data.set(flightMarker, PersistentDataType.BYTE, (byte) 1);
            }
            grantFlightPermission(player);
            player.setAllowFlight(true);
            player.setFlying(true);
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
        ItemDisplay display = player.getWorld().spawn(displayLocation(player), ItemDisplay.class, entity -> {
            entity.setItemStack(wings.clone());
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setTeleportDuration(2);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setPersistent(false);
            entity.setSilent(true);
        });
        displays.put(player.getUniqueId(), display);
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

    private void removeDisplay(UUID playerId) {
        ItemDisplay display = displays.remove(playerId);
        if (display != null && display.isValid()) {
            display.remove();
        }
        wingItems.remove(playerId);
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
            Location location = displayLocation(player);
            display.teleport(location);
        }
    }

    void close() {
        cancel();
        for (Player player : Bukkit.getOnlinePlayers()) {
            unequip(player);
        }
        for (UUID playerId : Map.copyOf(displays).keySet()) {
            removeDisplay(playerId);
        }
    }
}
