package dev.sinnernpc;

import com.destroystokyo.paper.entity.Pathfinder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;

public final class NpcNavigation {
    private NpcNavigation() {
    }

    public static boolean start(Mob mob, Location destination) {
        return start(mob, destination, false);
    }

    public static boolean startPlayerCarrier(Mob mob, Location destination) {
        return start(mob, destination, true);
    }

    private static boolean start(Mob mob, Location destination, boolean requireCompletePath) {
        Bukkit.getMobGoals().removeAllGoals(mob);
        mob.setAI(true);
        Pathfinder pathfinder = mob.getPathfinder();
        Pathfinder.PathResult path = requireCompletePath ? pathfinder.findPath(destination) : null;
        boolean started = requireCompletePath
                ? path != null && path.canReachFinalPoint() && path.getFinalPoint() != null
                    && path.getFinalPoint().distanceSquared(destination) <= 4.0 && pathfinder.moveTo(path)
                : pathfinder.moveTo(destination);
        if (!started) {
            mob.setAI(false);
            return false;
        }
        return true;
    }
}
