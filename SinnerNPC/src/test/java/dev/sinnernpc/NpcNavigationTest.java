package dev.sinnernpc;

import com.destroystokyo.paper.entity.Pathfinder;
import com.destroystokyo.paper.entity.ai.MobGoals;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyInt;

class NpcNavigationTest {
    @Test
    void steeringUsesRiderViewNormalizesDiagonalAndPreservesVerticalMotion() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        LivingEntity npc = mock(LivingEntity.class);
        Player rider = mock(Player.class);
        Input input = mock(Input.class);
        when(rider.getCurrentInput()).thenReturn(input);
        when(rider.getLocation()).thenReturn(new Location(world, 0, 64, 0, 90, 0));
        when(rider.getBoundingBox()).thenReturn(new BoundingBox(0, 65, 0, 0.6, 66.8, 0.6));
        when(npc.getWorld()).thenReturn(world);
        when(npc.getBoundingBox()).thenReturn(new BoundingBox(0, 64, 0, 0.6, 65, 0.6));
        when(npc.getVelocity()).thenReturn(new Vector(0, -0.1, 0));
        when(input.isForward()).thenReturn(true);
        when(input.isRight()).thenReturn(true);
        NpcNavigation.steer(npc, rider);
        org.mockito.ArgumentCaptor<Vector> velocity = org.mockito.ArgumentCaptor.forClass(Vector.class);
        verify(npc).setVelocity(velocity.capture());
        assertEquals(-0.18 / Math.sqrt(2), velocity.getValue().getX(), 1e-9);
        assertEquals(0.18 / Math.sqrt(2), velocity.getValue().getZ(), 1e-9);
        assertEquals(-0.1, velocity.getValue().getY(), 1e-9);
        verify(npc).setRotation(90, 0);
    }

    @Test
    void steeringStopsAtUnloadedChunksAndAllowsGroundJump() {
        World world = mock(World.class);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        LivingEntity npc = mock(LivingEntity.class);
        Player rider = mock(Player.class);
        Input input = mock(Input.class);
        when(rider.getCurrentInput()).thenReturn(input);
        when(rider.getLocation()).thenReturn(new Location(world, 15, 64, 0, 0, 0));
        when(rider.getBoundingBox()).thenReturn(new BoundingBox(15, 65, 0, 15.6, 66.8, 0.6));
        when(npc.getWorld()).thenReturn(world);
        when(npc.getBoundingBox()).thenReturn(new BoundingBox(15.3, 64, 0, 15.9, 65, 0.6));
        when(npc.getVelocity()).thenReturn(new Vector());
        when(npc.isOnGround()).thenReturn(true);
        when(input.isRight()).thenReturn(true);
        when(input.isJump()).thenReturn(true);
        NpcNavigation.steer(npc, rider);
        org.mockito.ArgumentCaptor<Vector> velocity = org.mockito.ArgumentCaptor.forClass(Vector.class);
        verify(npc).setVelocity(velocity.capture());
        assertEquals(0, velocity.getValue().getX(), 1e-9);
        assertEquals(0, velocity.getValue().getZ(), 1e-9);
        assertEquals(0.42, velocity.getValue().getY(), 1e-9);
        verify(world).isChunkLoaded(1, 0);
    }

    @Test
    void steeringDoesNotInterfereWithSneakDismount() {
        LivingEntity npc = mock(LivingEntity.class);
        Player rider = mock(Player.class);
        Input input = mock(Input.class);
        when(rider.getCurrentInput()).thenReturn(input);
        when(input.isSneak()).thenReturn(true);
        NpcNavigation.steer(npc, rider);
        verify(npc, never()).setVelocity(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void guidedGraphFindsConnectedPathsAndRemapsRemovedWaypoints() {
        World world = mock(World.class);
        Location point = new Location(world, 0, 64, 0);
        List<NpcDefinition.Waypoint> points = List.of(
                new NpcDefinition.Waypoint(point, 0), new NpcDefinition.Waypoint(point, 0),
                new NpcDefinition.Waypoint(point, 0), new NpcDefinition.Waypoint(point, 0));
        points = NpcGuideGraph.link(points, 0, 1, true);
        points = NpcGuideGraph.link(points, 1, 3, true);
        points = NpcGuideGraph.link(points, 0, 2, true);
        points = NpcGuideGraph.link(points, 2, 3, true);
        NpcGuideGraph.validate(points);
        assertEquals(List.of(0, 1, 3), NpcGuideGraph.path(points, 0, 3));
        points = NpcGuideGraph.remove(points, 1);
        NpcGuideGraph.validate(points);
        assertEquals(List.of(0, 1, 2), NpcGuideGraph.path(points, 0, 2));
        points = NpcGuideGraph.link(points, 1, 2, false);
        assertTrue(NpcGuideGraph.path(points, 0, 2).isEmpty());
        List<NpcDefinition.Waypoint> invalid = List.of(
                new NpcDefinition.Waypoint(point, 0, List.of(1)),
                new NpcDefinition.Waypoint(point, 0));
        assertThrows(IllegalArgumentException.class, () -> NpcGuideGraph.validate(invalid));
    }

    @Test
    void guidedNavigationRejectsPathThroughUnloadedChunk() {
        World world = mock(World.class);
        Location destination = new Location(world, 4, 64, 0);
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(destination)).thenReturn(path);
        when(path.canReachFinalPoint()).thenReturn(true);
        when(path.getFinalPoint()).thenReturn(destination);
        when(path.getPoints()).thenReturn(List.of(destination));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            assertFalse(NpcNavigation.startComplete(mob, destination));
            verify(pathfinder, never()).moveTo(path);
        }
    }

    @Test
    void wanderRejectsPathsOutsideTheRadiusOrThroughUnloadedChunks() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Location anchor = new Location(world, 0, 64, 0);
        Location destination = new Location(world, 4, 64, 0);
        NpcDefinition.WanderSettings bounds = new NpcDefinition.WanderSettings(anchor, 5);
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(destination)).thenReturn(path);
        when(path.canReachFinalPoint()).thenReturn(true);
        when(path.getFinalPoint()).thenReturn(destination);
        when(pathfinder.moveTo(path)).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            when(path.getPoints()).thenReturn(List.of(anchor, new Location(world, 6, 64, 0), destination));
            assertFalse(NpcNavigation.startWander(mob, destination, bounds));
            verify(pathfinder, never()).moveTo(path);
            when(path.getPoints()).thenReturn(List.of(anchor, destination));
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
            assertFalse(NpcNavigation.startWander(mob, destination, bounds));
            verify(pathfinder, never()).moveTo(path);
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            assertTrue(NpcNavigation.startWander(mob, destination, bounds));
            verify(pathfinder).moveTo(path);
        }
    }

    @Test
    void startsNavigationWithoutNormalMobGoals() {
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Location destination = mock(Location.class);
        MobGoals goals = mock(MobGoals.class);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.moveTo(destination)).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(goals);
            assertTrue(NpcNavigation.start(mob, destination));
            verify(goals).removeAllGoals(mob);
            verify(mob).setAI(true);
        }
    }

    @Test
    void unsuccessfulPathDisablesAi() {
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Location destination = mock(Location.class);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            assertFalse(NpcNavigation.start(mob, destination));
            verify(mob).setAI(false);
        }
    }

    @Test
    void playerCarrierRejectsIncompletePaths() {
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        Location destination = mock(Location.class);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(destination)).thenReturn(path);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            assertFalse(NpcNavigation.startPlayerCarrier(mob, destination));
            verify(pathfinder, never()).moveTo(path);
            verify(mob).setAI(false);
        }
    }

    @Test
    void playerCarrierStartsACompletePath() {
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        World world = mock(World.class);
        Location destination = new Location(world, 10.5, 65, 2.5);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(destination)).thenReturn(path);
        when(path.canReachFinalPoint()).thenReturn(true);
        when(path.getFinalPoint()).thenReturn(new Location(world, 10, 65, 2));
        when(pathfinder.moveTo(path)).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            assertTrue(NpcNavigation.startPlayerCarrier(mob, destination));
        }
    }

    @Test
    void playerCarrierRejectsAnAdjustedEndpointFarFromTheDestination() {
        Mob mob = mock(Mob.class);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        World world = mock(World.class);
        Location destination = new Location(world, 10, 200, 2);
        when(mob.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(destination)).thenReturn(path);
        when(path.canReachFinalPoint()).thenReturn(true);
        when(path.getFinalPoint()).thenReturn(new Location(world, 10, 65, 2));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            assertFalse(NpcNavigation.startPlayerCarrier(mob, destination));
            verify(pathfinder, never()).moveTo(path);
        }
    }
}
