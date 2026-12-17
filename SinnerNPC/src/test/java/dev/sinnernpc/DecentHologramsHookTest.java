package dev.sinnernpc;

import dev.sinnernpc.hook.DecentHologramsHook;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.DecentHologramsAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DecentHologramsHookTest {
    @Test
    void createsMovesAndRemovesItsOwnHologram() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        BukkitTask task = mock(BukkitTask.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.isPluginEnabled("DecentHolograms")).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        AtomicReference<Runnable> update = new AtomicReference<>();
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(5L), eq(5L)))
                .thenAnswer(call -> {
                    update.set(call.getArgument(1));
                    return task;
                });
        World world = mock(World.class);
        LivingEntity entity = mock(LivingEntity.class);
        Location first = new Location(world, 1, 70, 2);
        Location second = new Location(world, 2, 70, 2);
        when(entity.getLocation()).thenReturn(first.clone(), second.clone());
        when(entity.getHeight()).thenReturn(2.0);
        when(entity.isValid()).thenReturn(true);
        UUID id = UUID.randomUUID();
        NpcDefinition npc = new NpcDefinition(id, EntityType.VILLAGER, "Guide", first, "", "&aWelcome", "");
        DecentHologramsHook hook = new DecentHologramsHook(plugin);
        try (MockedStatic<DecentHologramsAPI> provider = mockStatic(DecentHologramsAPI.class);
                MockedStatic<DHAPI> api = mockStatic(DHAPI.class)) {
            Hologram hologram = mock(Hologram.class);
            api.when(() -> DHAPI.createHologram("sinnernpc_" + id, first.clone().add(0, 2.3, 0),
                    false, List.of("&aWelcome"))).thenReturn(hologram);
            hook.enable();
            assertTrue(hook.available());
            hook.show(npc, entity);
            update.get().run();
            api.verify(() -> DHAPI.moveHologram(hologram, second.clone().add(0, 2.3, 0)));
            hook.disable();
            verify(task).cancel();
            verify(hologram).delete();
        }
    }

    @Test
    void conflictingHologramNameIsNotRemoved() {
        Plugin plugin = mock(Plugin.class);
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugins.isPluginEnabled("DecentHolograms")).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), eq(5L), eq(5L))).thenReturn(mock(BukkitTask.class));
        LivingEntity entity = mock(LivingEntity.class);
        World world = mock(World.class);
        Location location = new Location(world, 0, 70, 0);
        when(entity.getLocation()).thenReturn(location.clone());
        UUID id = UUID.randomUUID();
        NpcDefinition npc = new NpcDefinition(id, EntityType.VILLAGER, "Guide", location, "", "Hello", "");
        DecentHologramsHook hook = new DecentHologramsHook(plugin);
        try (MockedStatic<DHAPI> api = mockStatic(DHAPI.class)) {
            api.when(() -> DHAPI.createHologram(eq("sinnernpc_" + id), any(Location.class), eq(false), eq(List.of("Hello"))))
                    .thenThrow(new IllegalArgumentException("name already exists"));
            hook.enable();
            assertThrows(IllegalArgumentException.class, () -> hook.show(npc, entity));
            hook.disable();
            api.verify(() -> DHAPI.removeHologram(any(String.class)), org.mockito.Mockito.never());
        }
    }
}
