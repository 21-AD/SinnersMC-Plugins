package dev.sinnernpc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

public final class NpcNavigation {
    private NpcNavigation() {
    }

    public static boolean start(Mob mob, Location destination) {
        Bukkit.getMobGoals().removeAllGoals(mob);
        mob.setAI(true);
        if (!mob.getPathfinder().moveTo(destination)) {
            mob.setAI(false);
            return false;
        }
        return true;
    }
}
