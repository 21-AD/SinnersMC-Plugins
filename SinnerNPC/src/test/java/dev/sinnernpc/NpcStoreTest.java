package dev.sinnernpc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class NpcStoreTest {
    @TempDir
    Path directory;

    @Test
    void persistsNpcAndPlayerCommand() throws Exception {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(world.key()).thenReturn(Key.key("minecraft", "overworld"));
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        UUID id = UUID.randomUUID();
        NpcDefinition npc = new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 2, 70, 5, 90, 0), "spawn %player%", "&aWelcome");
        NpcStore store = new NpcStore(directory.resolve("npcs.yml").toFile());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld(NamespacedKey.minecraft("overworld"))).thenReturn(world);
            store.save(Map.of(id, npc));
            NpcDefinition loaded = store.load().get(id);
            assertEquals(npc.type(), loaded.type());
            assertEquals(npc.name(), loaded.name());
            assertEquals(npc.location(), loaded.location());
            assertEquals(npc.clickCommand(), loaded.clickCommand());
            assertEquals(npc.hologramText(), loaded.hologramText());
            YamlConfiguration oldData = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            oldData.set("npcs." + id + ".hologram-text", null);
            oldData.save(directory.resolve("npcs.yml").toFile());
            assertEquals("", store.load().get(id).hologramText());
            store.save(Map.of());
            assertEquals(Map.of(), store.load());
        }
    }

    @Test
    void rejectsMalformedDataInsteadOfDiscardingIt() throws Exception {
        Path file = directory.resolve("npcs.yml");
        Files.writeString(file, "npcs:\n  invalid-id:\n    name: Example\n");
        NpcStore store = new NpcStore(file.toFile());
        assertThrows(InvalidConfigurationException.class, store::load);
        assertEquals("npcs:\n  invalid-id:\n    name: Example\n", Files.readString(file));
    }
}
