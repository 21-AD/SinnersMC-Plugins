package dev.sinnernpc;

import com.destroystokyo.paper.entity.Pathfinder;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

public final class NpcNavigation {
    private NpcNavigation() {
    }

    static void steer(LivingEntity npc, Player rider) {
        Input input = rider.getCurrentInput();
        if (input.isSneak()) {
            return;
        }
        int forward = (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0);
        int sideways = (input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0);
        float yaw = rider.getLocation().getYaw();
        if (!Float.isFinite(yaw)) {
            throw new IllegalStateException("Rider rotation is not finite");
        }
        double radians = Math.toRadians(yaw);
        double length = Math.hypot(forward, sideways);
        double x = length == 0 ? 0 : (-Math.sin(radians) * forward + Math.cos(radians) * sideways) * 0.18 / length;
        double z = length == 0 ? 0 : (Math.cos(radians) * forward + Math.sin(radians) * sideways) * 0.18 / length;
        if (!loadedAfterMove(npc.getWorld(), npc.getBoundingBox(), x, z)
                || !loadedAfterMove(npc.getWorld(), rider.getBoundingBox(), x, z)) {
            x = 0;
            z = 0;
        }
        double y = npc.getVelocity().getY();
        if (input.isJump() && npc.isOnGround()) {
            y = Math.max(y, 0.42);
        }
        npc.setRotation(yaw, 0);
        npc.setVelocity(new Vector(x, y, z));
    }

    private static boolean loadedAfterMove(World world, BoundingBox box, double x, double z) {
        BoundingBox moved = box.clone().shift(x, 0, z);
        int minX = (int) Math.floor(moved.getMinX()) >> 4;
        int maxX = (int) Math.floor(Math.nextDown(moved.getMaxX())) >> 4;
        int minZ = (int) Math.floor(moved.getMinZ()) >> 4;
        int maxZ = (int) Math.floor(Math.nextDown(moved.getMaxZ())) >> 4;
        for (int chunkX = minX; chunkX <= maxX; chunkX++) {
            for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                if (!world.isChunkLoaded(chunkX, chunkZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean start(Mob mob, Location destination) {
        return start(mob, destination, false);
    }

    public static boolean startPlayerCarrier(Mob mob, Location destination) {
        return start(mob, destination, true);
    }

    public static boolean startComplete(Mob mob, Location destination) {
        Bukkit.getMobGoals().removeAllGoals(mob);
        mob.setAI(true);
        Pathfinder pathfinder = mob.getPathfinder();
        Pathfinder.PathResult path = pathfinder.findPath(destination);
        boolean started = path != null && path.canReachFinalPoint() && path.getFinalPoint() != null
                && path.getFinalPoint().distanceSquared(destination) <= 4.0
                && pathInLoadedChunks(path) && pathfinder.moveTo(path);
        if (!started) {
            mob.setAI(false);
        }
        return started;
    }

    private static boolean isLoaded(Location point) {
        return point != null && point.getWorld() != null
                && point.getWorld().isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4);
    }

    static boolean pathInLoadedChunks(Pathfinder.PathResult path) {
        return path != null && path.getFinalPoint() != null && isLoaded(path.getFinalPoint())
                && path.getPoints() != null && !path.getPoints().isEmpty()
                && path.getPoints().stream().allMatch(NpcNavigation::isLoaded);
    }

    public static boolean startWander(Mob mob, Location destination, NpcDefinition.WanderSettings bounds) {
        Bukkit.getMobGoals().removeAllGoals(mob);
        mob.setAI(true);
        Pathfinder pathfinder = mob.getPathfinder();
        Pathfinder.PathResult path = pathfinder.findPath(destination);
        boolean started = path != null && path.canReachFinalPoint() && path.getFinalPoint() != null
                && path.getFinalPoint().distanceSquared(destination) <= 4.0
                && bounds.contains(path.getFinalPoint())
                && path.getFinalPoint().getWorld().isChunkLoaded(
                    path.getFinalPoint().getBlockX() >> 4, path.getFinalPoint().getBlockZ() >> 4)
                && pathWithinBounds(path, bounds) && pathfinder.moveTo(path);
        if (!started) {
            mob.setAI(false);
        }
        return started;
    }

    static boolean pathWithinBounds(Pathfinder.PathResult path, NpcDefinition.WanderSettings bounds) {
        return path != null && path.getPoints() != null && !path.getPoints().isEmpty()
                && path.getPoints().stream().allMatch(point -> bounds.contains(point)
                    && point.getWorld().isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4));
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
