package dev.sinnernpc;

import org.bukkit.Location;
import org.bukkit.entity.Player;

final class NpcLook {
    private NpcLook() {
    }

    static Player nearest(Location position, Iterable<? extends Player> players, double radius) {
        Player nearest = null;
        double nearestDistance = radius * radius;
        for (Player player : players) {
            double distance = player.getLocation().distanceSquared(position);
            if (distance <= nearestDistance) {
                nearest = player;
                nearestDistance = distance;
            }
        }
        return nearest;
    }
}
