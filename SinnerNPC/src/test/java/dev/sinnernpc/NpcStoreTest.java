package dev.sinnernpc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertNull;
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
                new Location(world, 2, 70, 5, 90, 0), "spawn %player%", "&aWelcome", "")
                .withTargetServer("lobby-2");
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
            assertEquals("lobby-2", loaded.targetServer());
            assertEquals("lobby-2", loaded.withType(EntityType.SHEEP).withLook(NpcDefinition.LookMode.NEAR)
                    .copy(UUID.randomUUID(), "Copy").targetServer());
            YamlConfiguration invalidServer = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidServer.set("npcs." + id + ".target-server", "bad/name");
            invalidServer.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            assertEquals(npc.hologramText(), loaded.hologramText());
            assertEquals("", loaded.skinName());
            NpcDefinition viewer = npc.withType(EntityType.PLAYER).withViewerSkin(true);
            store.save(Map.of(id, viewer));
            assertEquals(viewer, store.load().get(id));
            assertEquals(true, viewer.withName("Other").copy(UUID.randomUUID(), "Copy").viewerSkin());
            store.save(Map.of(id, npc.withViewerSkin(true)));
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition baby = npc.withAge(new NpcDefinition.AgeSettings(-24000, true));
            store.save(Map.of(id, baby));
            assertEquals(baby, store.load().get(id));
            YamlConfiguration invalidAge = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidAge.set("npcs." + id + ".age.locked", "not-a-boolean");
            invalidAge.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition despawned = npc.withSpawned(false);
            store.save(Map.of(id, despawned));
            assertEquals(despawned, store.load().get(id));
            YamlConfiguration invalidSpawn = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidSpawn.set("npcs." + id + ".spawned", "false");
            invalidSpawn.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition flagged = npc.withFlags(Map.of(NpcDefinition.Flag.GLOWING, true,
                    NpcDefinition.Flag.COLLIDABLE, false));
            store.save(Map.of(id, flagged));
            assertEquals(flagged, store.load().get(id));
            assertEquals(flagged.flags(), flagged.withAge(new NpcDefinition.AgeSettings(0, true)).flags());
            YamlConfiguration invalidFlag = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidFlag.set("npcs." + id + ".flags.GLOWING", "not-a-boolean");
            invalidFlag.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition sheep = npc.withType(EntityType.SHEEP)
                    .withFlags(Map.of(NpcDefinition.Flag.SHEARED, true, NpcDefinition.Flag.RIDABLE, true))
                    .withProperties(Map.of(NpcMobProperty.SHEEP_COLOR, "red"));
            store.save(Map.of(id, sheep));
            assertEquals(sheep, store.load().get(id));
            assertEquals(sheep.properties(), sheep.withLook(NpcDefinition.LookMode.NEAR).properties());
            assertEquals(sheep.properties(), sheep.copy(UUID.randomUUID(), "Copy").properties());
            NpcDefinition goat = npc.withType(EntityType.GOAT)
                    .withFlags(Map.of(NpcDefinition.Flag.GOAT_LEFT_HORN, false,
                            NpcDefinition.Flag.GOAT_SCREAMING, true));
            store.save(Map.of(id, goat));
            assertEquals(goat, store.load().get(id));
            NpcDefinition bee = npc.withType(EntityType.BEE)
                    .withProperties(Map.of(NpcMobProperty.ANGER_TICKS, "1200"));
            store.save(Map.of(id, bee));
            assertEquals(bee, store.load().get(id));
            NpcDefinition stand = npc.withType(EntityType.ARMOR_STAND)
                    .withFlags(Map.of(NpcDefinition.Flag.GRAVITY, false, NpcDefinition.Flag.ARMOR_STAND_ARMS, true))
                    .withProperties(Map.of(NpcMobProperty.ARMOR_STAND_LEFT_ARM_POSE, "90,0,-45"));
            store.save(Map.of(id, stand));
            assertEquals(stand, store.load().get(id));
            store.save(Map.of(id, sheep));
            YamlConfiguration invalidProperty = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidProperty.set("npcs." + id + ".properties.SHEEP_COLOR", "invalid");
            invalidProperty.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            store.save(Map.of(id, sheep));
            YamlConfiguration incompatibleFlag = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            incompatibleFlag.set("npcs." + id + ".flags.POWERED", true);
            incompatibleFlag.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition wandering = npc.withWander(
                    new NpcDefinition.WanderSettings(new Location(world, 2, 70, 5), 5));
            store.save(Map.of(id, wandering));
            assertEquals(wandering, store.load().get(id));
            assertEquals(wandering.wanderSettings(), wandering.withLook(NpcDefinition.LookMode.NEAR).wanderSettings());
            assertEquals(wandering.wanderSettings(), wandering.copy(UUID.randomUUID(), "Copy").wanderSettings());
            YamlConfiguration invalidWander = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidWander.set("npcs." + id + ".wander.radius", 0);
            invalidWander.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            NpcDefinition patrol = npc.withWaypoints(List.of(
                    new NpcDefinition.Waypoint(new Location(world, 4, 70, 5), 10),
                    new NpcDefinition.Waypoint(new Location(world, 8, 70, 5), 0))).withRouteReverse(true);
            store.save(Map.of(id, patrol));
            assertEquals(patrol, store.load().get(id));
            NpcDefinition guided = patrol.withWaypoints(NpcGuideGraph.link(patrol.waypoints(), 0, 1, true));
            guided = guided.withFlags(Map.of(NpcDefinition.Flag.GUIDE_ONLY, true));
            store.save(Map.of(id, guided));
            assertEquals(guided, store.load().get(id));
            assertEquals(guided.waypoints().getFirst().links(),
                    guided.copy(UUID.randomUUID(), "Copy").waypoints().getFirst().links());
            YamlConfiguration brokenGraph = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            brokenGraph.set("npcs." + id + ".waypoints", List.of(
                    Map.of("location", new Location(world, 4, 70, 5), "delay", 10, "links", List.of(1)),
                    Map.of("location", new Location(world, 8, 70, 5), "delay", 0)));
            brokenGraph.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            store.save(Map.of(id, patrol));
            YamlConfiguration legacyRoute = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            legacyRoute.set("npcs." + id + ".waypoints", List.of(new Location(world, 4, 70, 5)));
            legacyRoute.set("npcs." + id + ".route-reverse", null);
            legacyRoute.save(directory.resolve("npcs.yml").toFile());
            assertEquals(new NpcDefinition.Waypoint(new Location(world, 4, 70, 5), 0),
                    store.load().get(id).waypoints().getFirst());
            store.save(Map.of(id, patrol));
            YamlConfiguration invalidRoute = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            invalidRoute.set("npcs." + id + ".waypoints", "invalid");
            invalidRoute.save(directory.resolve("npcs.yml").toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            assertThrows(IllegalArgumentException.class,
                    () -> new NpcDefinition.Waypoint(new Location(world, 4, 70, 5), -1));
            store.save(Map.of(id, npc));
            YamlConfiguration oldData = YamlConfiguration.loadConfiguration(directory.resolve("npcs.yml").toFile());
            oldData.set("npcs." + id + ".hologram-text", null);
            oldData.set("npcs." + id + ".spawned", null);
            oldData.save(directory.resolve("npcs.yml").toFile());
            assertEquals("", store.load().get(id).hologramText());
            assertEquals(true, store.load().get(id).spawned());
            store.save(Map.of());
            assertEquals(Map.of(), store.load());
        }
    }

    @Test
    void persistsPlayerModelSkinAndAcceptsOlderNpcData() throws Exception {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(world.key()).thenReturn(Key.key("minecraft", "overworld"));
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        UUID id = UUID.randomUUID();
        NpcDefinition npc = new NpcDefinition(id, EntityType.PLAYER, "Player Guide",
                new Location(world, 0, 70, 0), "spawn", "Welcome", "Notch");
        Path file = directory.resolve("npcs.yml");
        NpcStore store = new NpcStore(file.toFile());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
            bukkit.when(() -> Bukkit.getWorld(NamespacedKey.minecraft("overworld"))).thenReturn(world);
            store.save(Map.of(id, npc));
            assertEquals(npc, store.load().get(id));
            NpcDefinition customized = npc.withDisplay("&aThe guide", false)
                    .withLook(NpcDefinition.LookMode.NEAR).withSkin("", "guide", true);
            store.save(Map.of(id, customized));
            assertEquals(customized, store.load().get(id));
            UUID skinUuid = UUID.randomUUID();
            NpcDefinition withUuid = customized.withSkinUuid(skinUuid);
            store.save(Map.of(id, withUuid));
            assertEquals(withUuid, store.load().get(id));
            NpcDefinition signed = withUuid.withSignedSkin("dGV4dHVyZQ==", "c2ln");
            store.save(Map.of(id, signed));
            assertEquals(signed, store.load().get(id));
            assertEquals(signed.signedSkin(), signed.withLook(NpcDefinition.LookMode.FAR).signedSkin());
            assertNull(signed.withSkin("Notch", "", false).signedSkin());
            assertNull(signed.withSkinUuid(skinUuid).signedSkin());
            YamlConfiguration badSigned = YamlConfiguration.loadConfiguration(file.toFile());
            badSigned.set("npcs." + id + ".skin-signature", null);
            badSigned.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            badSigned.set("npcs." + id + ".skin-signature", "not-base64!");
            badSigned.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            badSigned.set("npcs." + id + ".skin-signature", "c2ln");
            badSigned.set("npcs." + id + ".skin-name", "Notch");
            badSigned.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            store.save(Map.of(id, withUuid));
            YamlConfiguration invalid = YamlConfiguration.loadConfiguration(file.toFile());
            invalid.set("npcs." + id + ".skin-name", "Notch");
            invalid.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            invalid.set("npcs." + id + ".skin-name", "");
            invalid.set("npcs." + id + ".skin-uuid", "1-1-1-1-1");
            invalid.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
            store.save(Map.of(id, customized));
            YamlConfiguration oldData = YamlConfiguration.loadConfiguration(file.toFile());
            oldData.set("npcs." + id + ".skin-name", null);
            oldData.set("npcs." + id + ".display-name", null);
            oldData.set("npcs." + id + ".name-visible", null);
            oldData.set("npcs." + id + ".look-mode", null);
            oldData.set("npcs." + id + ".skin-texture", null);
            oldData.set("npcs." + id + ".slim-skin", null);
            oldData.save(file.toFile());
            assertEquals("", store.load().get(id).skinName());
            assertNull(store.load().get(id).skinUuid());
            assertEquals(npc.name(), store.load().get(id).displayName());
            assertEquals(true, store.load().get(id).nameVisible());
            assertEquals(NpcDefinition.LookMode.OFF, store.load().get(id).lookMode());
            oldData.set("npcs." + id + ".skin-name", "invalid name");
            oldData.save(file.toFile());
            assertThrows(InvalidConfigurationException.class, store::load);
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
