package dev.sinnernpc;

import com.destroystokyo.paper.entity.Pathfinder;
import com.destroystokyo.paper.entity.ai.MobGoals;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcNavigationTest {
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
