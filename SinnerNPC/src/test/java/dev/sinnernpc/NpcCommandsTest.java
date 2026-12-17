package dev.sinnernpc;

import dev.sinnernpc.hook.HookManager;
import com.destroystokyo.paper.entity.Pathfinder;
import com.destroystokyo.paper.entity.ai.MobGoals;
import com.destroystokyo.paper.profile.PlayerProfile;
import dev.sinnernpc.api.NpcInteractEvent;
import dev.sinnernpc.hook.ViewerSkins;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import io.papermc.paper.event.player.PlayerUntrackEntityEvent;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Salmon;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcCommandsTest {
    private SinnerNPCPlugin plugin;
    private NpcMessages messages;
    private Player player;
    private UUID playerId;
    private UUID id;
    private Map<UUID, NpcDefinition> npcs;
    private Map<UUID, UUID> selections;
    private NpcStore store;
    private NpcEditMenu editor;
    private PluginManager pluginManager;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(SinnerNPCPlugin.class, CALLS_REAL_METHODS);
        Server server = mock(Server.class);
        pluginManager = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(pluginManager);
        messages = mock(NpcMessages.class);
        player = mock(Player.class);
        playerId = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(playerId);
        id = UUID.randomUUID();
        npcs = new LinkedHashMap<>();
        npcs.put(id, new NpcDefinition(id, EntityType.PLAYER, "Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        selections = new LinkedHashMap<>();
        field("npcs", npcs);
        field("selections", selections);
        field("skinRefreshes", new LinkedHashMap<>());
        field("viewerSkins", new LinkedHashMap<>());
        field("spawned", new LinkedHashMap<>());
        field("walking", new LinkedHashMap<>());
        field("navigationCarriers", new LinkedHashMap<>());
        field("steeringMobs", new LinkedHashMap<>());
        field("patrols", new LinkedHashMap<>());
        field("wanderers", new LinkedHashMap<>());
        field("hooks", new HookManager());
        store = mock(NpcStore.class);
        field("store", store);
        field("messages", messages);
        editor = mock(NpcEditMenu.class);
        field("editor", editor);
    }

    private void field(String name, Object value) throws Exception {
        Field field = SinnerNPCPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }

    private void command(String... args) {
        assertTrue(plugin.onCommand(player, null, "snpc", args));
    }

    private List<String> complete(String... args) {
        return plugin.onTabComplete(player, null, "snpc", args);
    }

    @Test
    void completionFollowsSelectedAndExplicitTargets() {
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        assertTrue(complete("c").contains("create"));
        assertTrue(complete("create", "v").contains("villager"));
        assertEquals(List.of("Guide"), complete("flag", "g"));
        assertTrue(complete("flag", "Guide", "").contains("ridable"));
        assertEquals(List.of("on", "off"), complete("flag", "Guide", "ridable", ""));
        assertEquals(List.of(), complete("route", "mode", ""));
        selections.put(playerId, id);
        assertTrue(complete("flag", "").containsAll(List.of("Guide", "ridable")));
        assertEquals(List.of("loop", "reverse"), complete("route", "mode", ""));
        assertEquals(List.of("clear"), complete("gear", "hand", "c"));
        assertEquals(List.of("locked", "unlocked"), complete("age", "-24000", ""));
        assertEquals(List.of("on", "off"), complete("viewerskin", "o"));
        assertEquals(List.of(), complete("copy", "Guide", ""));
    }

    @Test
    void viewerSkinsFollowTrackingAndProfileChangesIndependently() throws Exception {
        ViewerSkins hook = mock(ViewerSkins.class);
        when(hook.name()).thenReturn("PaperViewerSkins");
        when(hook.available()).thenReturn(true);
        HookManager manager = new HookManager();
        manager.register(hook);
        field("hooks", manager);
        UUID entityId = UUID.randomUUID();
        Mannequin mannequin = mock(Mannequin.class);
        when(mannequin.getUniqueId()).thenReturn(entityId);
        when(mannequin.isValid()).thenReturn(true);
        when(mannequin.getProfile()).thenReturn(mock(ResolvableProfile.class));
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        npcs.put(id, npcs.get(id).withViewerSkin(true));
        NamespacedKey key = new NamespacedKey("sinnernpc", "npc");
        field("npcKey", key);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(mannequin.getPersistentDataContainer()).thenReturn(data);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        Player other = mock(Player.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("First");
        when(other.getName()).thenReturn("Second");
        when(player.isOnline()).thenReturn(true);
        when(other.isOnline()).thenReturn(true);
        when(mannequin.isTrackedBy(player)).thenReturn(true);
        when(mannequin.isTrackedBy(other)).thenReturn(true);
        when(mannequin.getTrackedBy()).thenReturn(java.util.Set.of(player, other));
        PlayerProfile firstProfile = mock(PlayerProfile.class);
        PlayerProfile secondProfile = mock(PlayerProfile.class);
        when(player.getPlayerProfile()).thenReturn(firstProfile);
        when(other.getPlayerProfile()).thenReturn(secondProfile);
        when(firstProfile.getProperties()).thenReturn(java.util.Set.of());
        when(secondProfile.getProperties()).thenReturn(java.util.Set.of());
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer().getScheduler()).thenReturn(scheduler);
        PlayerTrackEntityEvent first = mock(PlayerTrackEntityEvent.class);
        when(first.getEntity()).thenReturn(mannequin);
        when(first.getPlayer()).thenReturn(player);
        PlayerTrackEntityEvent second = mock(PlayerTrackEntityEvent.class);
        when(second.getEntity()).thenReturn(mannequin);
        when(second.getPlayer()).thenReturn(other);
        plugin.onTrack(first);
        plugin.onTrack(second);
        ArgumentCaptor<Runnable> tasks = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(2)).runTask(eq(plugin), tasks.capture());
        tasks.getAllValues().forEach(Runnable::run);
        verify(hook).showOwnSkin(player, mannequin);
        verify(hook).showOwnSkin(other, mannequin);
        Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateViewerSkins");
        update.setAccessible(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            update.invoke(plugin);
            verify(hook, times(1)).showOwnSkin(player, mannequin);
            when(player.getName()).thenReturn("Changed");
            update.invoke(plugin);
            verify(hook, times(2)).showOwnSkin(player, mannequin);
            verify(hook, times(1)).showOwnSkin(other, mannequin);
            PlayerUntrackEntityEvent untrack = mock(PlayerUntrackEntityEvent.class);
            when(untrack.getEntity()).thenReturn(mannequin);
            when(untrack.getPlayer()).thenReturn(other);
            plugin.onUntrack(untrack);
            update.invoke(plugin);
            verify(hook, times(2)).showOwnSkin(other, mannequin);
        }
    }

    @Test
    void viewerSkinCommandRequiresHookAndPreservesSavedSkin() throws Exception {
        selections.put(playerId, id);
        npcs.put(id, npcs.get(id).withSkin("Notch", "", false).withSpawned(false));
        command("viewerskin", "on");
        assertFalse(npcs.get(id).viewerSkin());
        verify(messages).send(player, "viewer-skin-unavailable");
        ViewerSkins hook = mock(ViewerSkins.class);
        when(hook.name()).thenReturn("PaperViewerSkins");
        when(hook.available()).thenReturn(true);
        HookManager manager = new HookManager();
        manager.register(hook);
        field("hooks", manager);
        command("viewerskin", "on");
        assertTrue(npcs.get(id).viewerSkin());
        assertEquals("Notch", npcs.get(id).skinName());
        command("viewerskin", "off");
        assertFalse(npcs.get(id).viewerSkin());
        assertEquals("Notch", npcs.get(id).skinName());
        command("viewerskin", "on");
        command("skin", "Alex");
        assertFalse(npcs.get(id).viewerSkin());
        assertEquals("Alex", npcs.get(id).skinName());
    }

    @Test
    void disablingViewerSkinRestoresTheSavedProfileToTrackedPlayers() throws Exception {
        ViewerSkins hook = mock(ViewerSkins.class);
        when(hook.name()).thenReturn("PaperViewerSkins");
        when(hook.available()).thenReturn(true);
        HookManager manager = new HookManager();
        manager.register(hook);
        field("hooks", manager);
        UUID entityId = UUID.randomUUID();
        Mannequin mannequin = mock(Mannequin.class);
        when(mannequin.getUniqueId()).thenReturn(entityId);
        when(mannequin.isValid()).thenReturn(true);
        when(mannequin.getTrackedBy()).thenReturn(java.util.Set.of(player));
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        selections.put(playerId, id);
        npcs.put(id, npcs.get(id).withSkin("Notch", "", false).withViewerSkin(true));
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer().getScheduler()).thenReturn(scheduler);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            command("viewerskin", "off");
            ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), task.capture());
            task.getValue().run();
        }
        verify(hook).restoreSkin(player, mannequin);
        assertEquals("Notch", npcs.get(id).skinName());
        assertFalse(npcs.get(id).viewerSkin());
    }

    @Test
    void completionSupportsMultiWordSelectionAndPermissions() {
        UUID other = UUID.randomUUID();
        npcs.put(other, new NpcDefinition(other, EntityType.PLAYER, "My Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        assertTrue(complete("").isEmpty());
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        assertEquals(List.of("Guide"), complete("sel", "My", "G"));
        assertTrue(complete("select", id.toString().substring(0, 6)).contains(id.toString()));
        assertTrue(complete("migrate", "citizens", "import", "-").contains("--partial"));
    }

    @Test
    void selectedCommandsRetainOtherSettingsAndRemovalClearsSelection() {
        command("sel", "gUiDe");
        assertEquals(id, selections.get(playerId));
        command("display", "&a", "Welcome");
        command("namevisible", "off");
        command("looknear");
        command("skin", "https://namemc.com/profile/Notch");
        NpcDefinition changed = npcs.get(id);
        assertEquals("&a Welcome", changed.displayName());
        assertFalse(changed.nameVisible());
        assertEquals(NpcDefinition.LookMode.NEAR, changed.lookMode());
        assertEquals("Notch", changed.skinName());
        command("lookfar", "Guide");
        assertEquals(NpcDefinition.LookMode.FAR, npcs.get(id).lookMode());
        command("rename", "Shop");
        assertEquals("Shop", npcs.get(id).name());
        assertEquals("&a Welcome", npcs.get(id).displayName());
        command("looknear", "off");
        assertEquals(NpcDefinition.LookMode.OFF, npcs.get(id).lookMode());
        command("remove");
        assertFalse(npcs.containsKey(id));
        assertFalse(selections.containsKey(playerId));
    }

    @Test
    void editCommandUsesExplicitOrSelectedNpc() {
        command("edit", "Guide");
        assertEquals(id, selections.get(playerId));
        command("edit");
        verify(editor, times(2)).open(player, id);
    }

    @Test
    void duplicateNamesAreRejectedBeforeCreatingAnNpc() {
        command("create", "player", "gUiDe");
        assertEquals(1, npcs.size());
        verify(messages).send(player, "duplicate-name");
    }

    @Test
    void unsuccessfulSelectionClearsThePreviousTarget() {
        command("sel", "Guide");
        command("sel", "missing");
        assertFalse(selections.containsKey(playerId));
        command("remove");
        assertTrue(npcs.containsKey(id));
    }

    @Test
    void playerUuidSkinsCanBeSetSwitchedAndCleared() {
        UUID uuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        command("sel", "Guide");
        command("skin", uuid.toString().replace("-", ""));
        assertEquals(uuid, npcs.get(id).skinUuid());
        command("looknear");
        assertEquals(uuid, npcs.get(id).skinUuid());
        command("skin", "1-1-1-1-1");
        assertEquals(uuid, npcs.get(id).skinUuid());
        verify(messages).send(player, "invalid-skin");
        command("skin", "Guide", "Notch");
        assertNull(npcs.get(id).skinUuid());
        assertEquals("Notch", npcs.get(id).skinName());
        command("skin", "https://namemc.com/profile/" + uuid);
        assertEquals(uuid, npcs.get(id).skinUuid());
        command("skin", "clear");
        assertNull(npcs.get(id).skinUuid());
        assertEquals("", npcs.get(id).skinName());
    }

    @Test
    void gazeSelectsOnlyTheEntityActuallyHit() throws Exception {
        World world = mock(World.class);
        Location eye = new Location(world, 0, 64, 0);
        when(player.getWorld()).thenReturn(world);
        when(player.getEyeLocation()).thenReturn(eye);
        Entity entity = mock(Entity.class);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        NamespacedKey key = new NamespacedKey("sinnernpc", "npc");
        field("npcKey", key);
        when(entity.getPersistentDataContainer()).thenReturn(data);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        RayTraceResult hit = mock(RayTraceResult.class);
        when(hit.getHitEntity()).thenReturn(entity);
        when(world.rayTrace(any(Location.class), any(), anyDouble(), any(), anyBoolean(), anyDouble(), any()))
                .thenReturn(hit);
        command("sel");
        assertEquals(id, selections.get(playerId));
    }

    @Test
    void ageCommandPersistsAndAppliesOnlyValidAgeableSettings() throws Exception {
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("sel", "Guide");
            command("age", "-24000", "locked");
            assertEquals(new NpcDefinition.AgeSettings(-24000, true), npcs.get(id).ageSettings());
            verify(entity).setAge(-24000);
            verify(entity).setAgeLock(true);
            command("age", "invalid", "locked");
            command("age", "0", "invalid");
            assertEquals(new NpcDefinition.AgeSettings(-24000, true), npcs.get(id).ageSettings());
        }
        npcs.put(id, new NpcDefinition(id, EntityType.PLAYER, "Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        command("age", "0", "locked");
        assertNull(npcs.get(id).ageSettings());
        verify(messages).send(player, "age-unavailable");
    }

    @Test
    void despawnKeepsDefinitionAndSpawnRestoresItWhenChunkLoads() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        UUID entityId = UUID.randomUUID();
        Entity entity = mock(Entity.class);
        Map<UUID, UUID> active = new LinkedHashMap<>(Map.of(id, entityId));
        field("spawned", active);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("sel", "Guide");
            command("despawn");
            assertFalse(npcs.get(id).spawned());
            assertTrue(active.isEmpty());
            assertEquals(id, selections.get(playerId));
            verify(entity).remove();
            command("looknear");
            assertFalse(npcs.get(id).spawned());
            command("flag", "glowing", "on");
            command("spawn");
            assertTrue(npcs.get(id).spawned());
            assertTrue(active.isEmpty());
            Villager spawnedEntity = mock(Villager.class);
            UUID newEntityId = UUID.randomUUID();
            when(spawnedEntity.getUniqueId()).thenReturn(newEntityId);
            when(spawnedEntity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
            when(world.isChunkLoaded(0, 0)).thenReturn(true);
            when(world.spawnEntity(any(Location.class), eq(EntityType.VILLAGER))).thenReturn(spawnedEntity);
            field("npcKey", new NamespacedKey("sinnernpc", "npc"));
            Chunk chunk = mock(Chunk.class);
            ChunkLoadEvent load = mock(ChunkLoadEvent.class);
            when(load.getWorld()).thenReturn(world);
            when(load.getChunk()).thenReturn(chunk);
            plugin.onChunkLoad(load);
            assertEquals(newEntityId, active.get(id));
            verify(spawnedEntity).setGlowing(true);
        }
    }

    @Test
    void flagsAreSavedAndAppliedWithoutChangingOtherSettings() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("sel", "Guide");
            command("flag", "glowing", "on");
            command("flag", "silent", "on");
            command("flag", "collidable", "off");
            verify(entity).setGlowing(true);
            verify(entity).setSilent(true);
            verify(entity).setCollidable(false);
            assertEquals(Map.of(NpcDefinition.Flag.GLOWING, true, NpcDefinition.Flag.SILENT, true,
                    NpcDefinition.Flag.COLLIDABLE, false), npcs.get(id).flags());
            command("flag", "glowing", "invalid");
            verify(messages).send(player, "flag-usage");
            command("looknear");
            assertEquals(true, npcs.get(id).flags().get(NpcDefinition.Flag.GLOWING));
        }
    }

    @Test
    void mobFlagsRequireCompatibleTypesAndApplyToLoadedEntities() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.SHEEP, "Guide",
                new Location(world, 0, 64, 0), "", "", "").withSpawned(false));
        Sheep sheep = mock(Sheep.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        selections.put(playerId, id);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(sheep);
            assertTrue(complete("flag", "").contains("sheared"));
            assertFalse(complete("flag", "").contains("powered"));
            command("flag", "powered", "on");
            verify(messages).send(player, "flag-incompatible");
            assertFalse(npcs.get(id).flags().containsKey(NpcDefinition.Flag.POWERED));
            command("flag", "sheared", "on");
            verify(sheep).setSheared(true);
            command("type", "villager");
            verify(messages).send(player, "type-clear-flags");
            assertEquals(EntityType.SHEEP, npcs.get(id).type());
            command("flag", "sheared", "off");
            command("type", "villager");
            assertEquals(EntityType.VILLAGER, npcs.get(id).type());
            assertFalse(npcs.get(id).flags().containsKey(NpcDefinition.Flag.SHEARED));
        }
    }

    @Test
    void mobPropertiesValidateApplyAndPreserveOverrides() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.SHEEP, "Guide",
                new Location(world, 0, 64, 0), "", "", "").withSpawned(false));
        Sheep sheep = mock(Sheep.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        selections.put(playerId, id);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(sheep);
            assertTrue(complete("property", "").contains("sheep_color"));
            assertFalse(complete("property", "").contains("horse_color"));
            assertTrue(complete("property", "sheep_color", "").containsAll(List.of("clear", "red")));
            command("property", "horse_color", "white");
            verify(messages).send(player, "property-incompatible");
            command("property", "sheep_color", "not-a-color");
            verify(messages).send(player, "property-invalid");
            assertTrue(npcs.get(id).properties().isEmpty());
            command("property", "sheep_color", "ReD");
            verify(sheep).setColor(DyeColor.RED);
            assertEquals("red", npcs.get(id).properties().get(NpcMobProperty.SHEEP_COLOR));
            command("property", "list");
            verify(messages).send(player, "property-list", "count", "1");
            verify(messages).send(player, "property-entry", "property", "sheep_color", "value", "red");
            command("type", "villager");
            verify(messages).send(player, "type-clear-properties");
            assertEquals(EntityType.SHEEP, npcs.get(id).type());
            command("property", "sheep_color", "clear");
            assertTrue(npcs.get(id).properties().isEmpty());
            verify(messages).send(player, "property-cleared");
            command("type", "villager");
            assertEquals(EntityType.VILLAGER, npcs.get(id).type());
        }
        assertTrue(NpcMobProperty.SLIME_SIZE.valid("64"));
        assertFalse(NpcMobProperty.SLIME_SIZE.valid("65"));
        assertFalse(NpcMobProperty.SLIME_SIZE.valid("0"));
    }

    @Test
    void mobPropertiesAreReappliedWhenTheNpcSpawns() throws Exception {
        World world = mock(World.class);
        Location location = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.SHEEP, "Guide", location, "", "", "")
                .withProperties(Map.of(NpcMobProperty.SHEEP_COLOR, "blue")));
        Sheep sheep = mock(Sheep.class);
        when(sheep.getUniqueId()).thenReturn(UUID.randomUUID());
        when(sheep.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(world.spawnEntity(any(Location.class), eq(EntityType.SHEEP))).thenReturn(sheep);
        field("npcKey", new NamespacedKey("sinnernpc", "npc"));
        ChunkLoadEvent load = mock(ChunkLoadEvent.class);
        when(load.getWorld()).thenReturn(world);
        when(load.getChunk()).thenReturn(mock(Chunk.class));
        plugin.onChunkLoad(load);
        verify(sheep).setColor(DyeColor.BLUE);
    }

    @Test
    void guideOnlyPreventsAutomaticPatrolButAllowsManualStart() throws Exception {
        World world = mock(World.class);
        Location location = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", location, "", "", "")
                .withWaypoints(List.of(new NpcDefinition.Waypoint(new Location(world, 3, 64, 0), 0)))
                .withFlags(Map.of(NpcDefinition.Flag.GUIDE_ONLY, true)));
        Map<UUID, Object> activePatrols = new LinkedHashMap<>();
        field("patrols", activePatrols);
        selections.put(playerId, id);
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        when(entity.getUniqueId()).thenReturn(entityId);
        when(entity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(world.spawnEntity(any(Location.class), eq(EntityType.VILLAGER))).thenReturn(entity);
        field("npcKey", new NamespacedKey("sinnernpc", "npc"));
        ChunkLoadEvent load = mock(ChunkLoadEvent.class);
        when(load.getWorld()).thenReturn(world);
        when(load.getChunk()).thenReturn(mock(Chunk.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            plugin.onChunkLoad(load);
            assertTrue(activePatrols.isEmpty());
            command("route", "start");
            assertTrue(activePatrols.containsKey(id));
            command("flag", "guide_only", "on");
            assertTrue(activePatrols.isEmpty());
        }
    }

    @Test
    void mobPropertyFailureReportsThatTheOverrideWasSaved() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.SHEEP, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        selections.put(playerId, id);
        Sheep sheep = mock(Sheep.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        doThrow(new IllegalStateException("entity rejected color")).when(sheep).setColor(DyeColor.RED);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(sheep);
            command("property", "sheep_color", "red");
            verify(messages).send(player, "property-apply-failed");
            verify(messages, never()).send(player, "property-updated");
            assertEquals("red", npcs.get(id).properties().get(NpcMobProperty.SHEEP_COLOR));
        }
    }

    @Test
    void mobSpecificFlagsAndVariantsApplyOnlyToCompatibleEntities() throws Exception {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.BEE, "Guide", origin, "", "", ""));
        selections.put(playerId, id);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        Bee bee = mock(Bee.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(bee);
            command("flag", "nectar", "on");
            verify(bee).setHasNectar(true);
            command("flag", "saddled", "on");
            verify(messages).send(player, "flag-incompatible");
        }
        Salmon salmon = mock(Salmon.class);
        NpcMobProperty.SALMON_VARIANT.apply(salmon, "large");
        verify(salmon).setVariant(Salmon.Variant.LARGE);
        assertTrue(NpcMobProperty.PUFFERFISH_PUFF.valid("2"));
        assertFalse(NpcMobProperty.PUFFERFISH_PUFF.valid("3"));
        assertTrue(NpcMobProperty.CAT_VARIANT.supports(EntityType.CAT));
        assertFalse(NpcMobProperty.CAT_VARIANT.valid("invalid:key:extra"));
    }

    @Test
    void additionalMobControlsValidateAndApply() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.GOAT, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        selections.put(playerId, id);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        org.bukkit.entity.Goat goat = mock(org.bukkit.entity.Goat.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(goat);
            assertTrue(complete("flag", "").contains("goat_left_horn"));
            command("flag", "goat_left_horn", "off");
            command("flag", "goat_screaming", "on");
            command("flag", "gravity", "off");
            verify(goat).setLeftHorn(false);
            verify(goat).setScreaming(true);
            verify(goat).setGravity(false);
            assertEquals(false, npcs.get(id).flags().get(NpcDefinition.Flag.GOAT_LEFT_HORN));
            command("property", "anger_ticks", "100");
            verify(messages).send(player, "property-incompatible");
        }

        assertTrue(NpcMobProperty.ANGER_TICKS.supports(EntityType.BEE));
        assertTrue(NpcMobProperty.ANGER_TICKS.supports(EntityType.ZOMBIFIED_PIGLIN));
        assertFalse(NpcMobProperty.ANGER_TICKS.supports(EntityType.GOAT));
        assertTrue(NpcMobProperty.ANGER_TICKS.valid("0"));
        assertFalse(NpcMobProperty.ANGER_TICKS.valid("-1"));
        assertFalse(NpcMobProperty.ANGER_TICKS.valid("2147483648"));
        Bee bee = mock(Bee.class);
        NpcMobProperty.ANGER_TICKS.apply(bee, "1200");
        verify(bee).setAnger(1200);
        org.bukkit.entity.PigZombie pigZombie = mock(org.bukkit.entity.PigZombie.class);
        NpcMobProperty.ANGER_TICKS.apply(pigZombie, "200");
        verify(pigZombie).setAnger(200);
        assertTrue(NpcMobProperty.LLAMA_STRENGTH.valid("5"));
        assertFalse(NpcMobProperty.LLAMA_STRENGTH.valid("6"));
        assertFalse(NpcMobProperty.VILLAGER_LEVEL.valid("0"));
        assertFalse(NpcMobProperty.VILLAGER_EXPERIENCE.valid("-1"));
        org.bukkit.entity.Sniffer sniffer = mock(org.bukkit.entity.Sniffer.class);
        NpcMobProperty.SNIFFER_STATE.apply(sniffer, "sniffing");
        verify(sniffer).setState(org.bukkit.entity.Sniffer.State.SNIFFING);
    }

    @Test
    void mobFlagFailureReportsThatTheOverrideWasSaved() throws Exception {
        npcs.put(id, npcs.get(id).withType(EntityType.GOAT));
        selections.put(playerId, id);
        org.bukkit.entity.Goat goat = mock(org.bukkit.entity.Goat.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        doThrow(new IllegalStateException("entity rejected flag")).when(goat).setScreaming(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(goat);
            command("flag", "goat_screaming", "on");
            verify(messages).send(player, "flag-apply-failed");
            verify(messages, never()).send(player, "flag-updated");
            assertEquals(true, npcs.get(id).flags().get(NpcDefinition.Flag.GOAT_SCREAMING));
        }
    }

    @Test
    void armorStandPoseAcceptsFiniteDegreesAndAppliesTheCorrectLimb() throws Exception {
        npcs.put(id, npcs.get(id).withType(EntityType.ARMOR_STAND));
        selections.put(playerId, id);
        org.bukkit.entity.ArmorStand stand = mock(org.bukkit.entity.ArmorStand.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(stand);
            command("property", "armor_stand_left_arm_pose", "90,0,-45");
            verify(stand).setLeftArmPose(new org.bukkit.util.EulerAngle(Math.PI / 2, 0, -Math.PI / 4));
            assertEquals("90,0,-45", npcs.get(id).properties().get(NpcMobProperty.ARMOR_STAND_LEFT_ARM_POSE));
            command("property", "armor_stand_left_arm_pose", "0,NaN,0");
            verify(messages).send(player, "property-invalid");
            assertEquals("90,0,-45", npcs.get(id).properties().get(NpcMobProperty.ARMOR_STAND_LEFT_ARM_POSE));
        }
        assertFalse(NpcMobProperty.ARMOR_STAND_HEAD_POSE.valid("0,0"));
        assertFalse(NpcMobProperty.ARMOR_STAND_HEAD_POSE.valid("0,Infinity,0"));
        assertTrue(NpcMobProperty.ARMOR_STAND_HEAD_POSE.valid("720,0,-360"));
    }

    @Test
    void skinRefreshResolvesAsynchronouslyWithoutReplacingSavedSource() throws Exception {
        UUID account = UUID.randomUUID();
        npcs.put(id, npcs.get(id).withSkinUuid(account));
        selections.put(playerId, id);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        Mannequin mannequin = mock(Mannequin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        PlayerProfile profile = mock(PlayerProfile.class);
        CompletableFuture<PlayerProfile> future = new CompletableFuture<>();
        ResolvableProfile refreshed = mock(ResolvableProfile.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.isEnabled()).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.createProfileExact(account, null)).thenReturn(profile);
        when(profile.update()).thenReturn(future);
        when(profile.isComplete()).thenReturn(true);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(BukkitTask.class);
        });
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<ResolvableProfile> profiles = mockStatic(ResolvableProfile.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            profiles.when(() -> ResolvableProfile.resolvableProfile(profile)).thenReturn(refreshed);
            command("skinrefresh");
            verify(mannequin, never()).setProfile(any());
            future.complete(profile);
            verify(mannequin).setProfile(refreshed);
            verify(messages).send(player, "skin-refreshed");
            assertEquals(account, npcs.get(id).skinUuid());
        }
    }

    @Test
    void skinRefreshIsCancelledWhenNpcDespawns() throws Exception {
        UUID account = UUID.randomUUID();
        npcs.put(id, npcs.get(id).withSkinUuid(account));
        selections.put(playerId, id);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        Mannequin mannequin = mock(Mannequin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        PlayerProfile profile = mock(PlayerProfile.class);
        CompletableFuture<PlayerProfile> future = new CompletableFuture<>();
        when(plugin.getServer()).thenReturn(server);
        when(plugin.isEnabled()).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.createProfileExact(account, null)).thenReturn(profile);
        when(profile.update()).thenReturn(future);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(BukkitTask.class);
        });
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            command("skinrefresh");
            command("despawn");
            future.complete(profile);
            verify(mannequin, never()).setProfile(any());
            verify(messages).send(player, "skin-refresh-cancelled");
        }
    }

    @Test
    void skinRefreshReportsResolutionFailureAndUnsupportedSnapshots() throws Exception {
        UUID account = UUID.randomUUID();
        npcs.put(id, npcs.get(id).withSkinUuid(account));
        selections.put(playerId, id);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        Mannequin mannequin = mock(Mannequin.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        PlayerProfile profile = mock(PlayerProfile.class);
        CompletableFuture<PlayerProfile> future = new CompletableFuture<>();
        when(plugin.getServer()).thenReturn(server);
        when(plugin.isEnabled()).thenReturn(true);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.createProfileExact(account, null)).thenReturn(profile);
        when(profile.update()).thenReturn(future);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(BukkitTask.class);
        });
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            command("skinrefresh");
            future.complete(profile);
            verify(messages).send(player, "skin-refresh-failed");
            verify(mannequin, never()).setProfile(any());
            npcs.put(id, npcs.get(id).withSignedSkin("dGV4dHVyZQ==", "c2ln"));
            command("skinrefresh");
            verify(messages).send(player, "skin-refresh-no-source");
        }
    }

    @Test
    void wanderPersistsItsAnchorAndStopsIfNpcLeavesTheArea() throws Exception {
        World world = mock(World.class);
        Location anchor = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", anchor, "", "", ""));
        selections.put(playerId, id);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(anchor);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getLocation()).thenReturn(anchor);
        when(entity.teleport(anchor)).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("wander", "here", "5");
            assertEquals(5, npcs.get(id).wanderSettings().radius());
            when(entity.getLocation()).thenReturn(new Location(world, 6, 64, 0));
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateWandering");
            update.setAccessible(true);
            update.invoke(plugin);
            verify(entity).teleport(anchor);
            command("wander", "start");
            verify(messages).send(player, "wander-unavailable");
            command("wander", "stop");
            assertNull(npcs.get(id).wanderSettings());
        }
    }

    @Test
    void wanderStopsAReplannedPathThatLeavesTheBoundary() throws Exception {
        World world = mock(World.class);
        Location anchor = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", anchor, "", "", ""));
        selections.put(playerId, id);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(anchor);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getLocation()).thenReturn(anchor);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        when(entity.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.hasPath()).thenReturn(true);
        when(pathfinder.getCurrentPath()).thenReturn(path);
        when(path.getPoints()).thenReturn(List.of(new Location(world, 6, 64, 0)));
        BukkitTask task = mock(BukkitTask.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("wander", "here", "5");
            field("walking", new LinkedHashMap<>(Map.of(id, task)));
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateWandering");
            update.setAccessible(true);
            update.invoke(plugin);
            verify(task).cancel();
            verify(pathfinder).stopPathfinding();
            verify(entity).setAI(false);
        }
    }

    @Test
    void wanderRejectsAnchorThatExcludesSavedSpawn() {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        selections.put(playerId, id);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, 10, 64, 0));
        command("wander", "here", "5");
        assertNull(npcs.get(id).wanderSettings());
        verify(messages).send(player, "wander-outside");
    }

    @Test
    void selectedWanderHereIsNotConfusedWithAnNpcNamedHere() {
        World world = mock(World.class);
        Location anchor = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", anchor, "", "", ""));
        UUID other = UUID.randomUUID();
        npcs.put(other, new NpcDefinition(other, EntityType.VILLAGER, "here", anchor, "", "", ""));
        selections.put(playerId, id);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(anchor);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        assertTrue(complete("wander", "here", "").containsAll(List.of("5", "start", "stop")));
        command("wander", "here", "5");
        assertEquals(5, npcs.get(id).wanderSettings().radius());
        assertNull(npcs.get(other).wanderSettings());
        npcs.put(other, npcs.get(other).withWander(new NpcDefinition.WanderSettings(anchor, 5)));
        command("wander", "here", "stop");
        assertNull(npcs.get(other).wanderSettings());
        assertEquals(5, npcs.get(id).wanderSettings().radius());
    }

    @Test
    void wanderRemovesPlayerModelCarrierBeforeItCanMoveOutsideTheArea() throws Exception {
        World world = mock(World.class);
        Location anchor = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.PLAYER, "Guide", anchor, "", "", ""));
        selections.put(playerId, id);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(anchor);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        Mannequin mannequin = mock(Mannequin.class);
        WanderingTrader carrier = mock(WanderingTrader.class);
        UUID entityId = UUID.randomUUID();
        UUID carrierId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(mannequin.isValid()).thenReturn(true);
        when(mannequin.getLocation()).thenReturn(anchor);
        when(carrier.getLocation()).thenReturn(new Location(world, 6, 64, 0));
        BukkitTask task = mock(BukkitTask.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            bukkit.when(() -> Bukkit.getEntity(carrierId)).thenReturn(carrier);
            command("wander", "here", "5");
            field("walking", new LinkedHashMap<>(Map.of(id, task)));
            field("navigationCarriers", new LinkedHashMap<>(Map.of(id, carrierId)));
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateWandering");
            update.setAccessible(true);
            update.invoke(plugin);
            verify(task).cancel();
            verify(carrier).remove();
            verify(mannequin, never()).teleport(any(Location.class));
        }
    }

    @Test
    void rideableNpcMountsOnClickAndSneakingPreservesItsAction() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "help %player%", "", "")
                .withFlags(Map.of(NpcDefinition.Flag.RIDABLE, true)));
        Entity entity = mock(Entity.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        NamespacedKey key = new NamespacedKey("sinnernpc", "npc");
        field("npcKey", key);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(entity.getPersistentDataContainer()).thenReturn(data);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        when(entity.getUniqueId()).thenReturn(entityId);
        when(entity.getPassengers()).thenReturn(java.util.List.of());
        when(entity.addPassenger(player)).thenReturn(true);
        when(player.hasPermission("sinnernpc.ride")).thenReturn(true);
        when(player.getName()).thenReturn("Tester");
        when(player.performCommand("help Tester")).thenReturn(true);
        PlayerInteractEntityEvent event = mock(PlayerInteractEntityEvent.class);
        when(event.getRightClicked()).thenReturn(entity);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        plugin.onInteract(event);
        verify(entity).addPassenger(player);
        verify(player, never()).performCommand(any());
        when(player.isSneaking()).thenReturn(true);
        plugin.onInteract(event);
        verify(player).performCommand("help Tester");
        verify(event, times(2)).setCancelled(true);
    }

    @Test
    void transferFiresCancellableEventAndSendsProxyMessage() throws Exception {
        npcs.put(id, npcs.get(id).withAction("help").withTargetServer("lobby-2"));
        Entity entity = mock(Entity.class);
        UUID entityId = UUID.randomUUID();
        when(entity.getUniqueId()).thenReturn(entityId);
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        NamespacedKey key = new NamespacedKey("sinnernpc", "npc");
        field("npcKey", key);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(entity.getPersistentDataContainer()).thenReturn(data);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        PlayerInteractEntityEvent event = mock(PlayerInteractEntityEvent.class);
        when(event.getRightClicked()).thenReturn(entity);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        org.mockito.Mockito.doAnswer(invocation -> {
            NpcInteractEvent npcEvent = invocation.getArgument(0);
            assertEquals(id, npcEvent.getNpcId());
            assertEquals("Guide", npcEvent.getNpcName());
            assertEquals(player, npcEvent.getPlayer());
            npcEvent.setCancelled(true);
            return null;
        }).doNothing().when(pluginManager).callEvent(any(NpcInteractEvent.class));
        plugin.onInteract(event);
        verify(player, never()).sendPluginMessage(any(), any(), any());
        plugin.onInteract(event);
        ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
        verify(player).sendPluginMessage(eq(plugin), eq("BungeeCord"), bytes.capture());
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes.getValue()));
        assertEquals("Connect", input.readUTF());
        assertEquals("lobby-2", input.readUTF());
        assertEquals(0, input.available());
        verify(player, never()).performCommand(any());
    }

    @Test
    void serverAndCenterCommandsPreserveSettings() {
        World world = mock(World.class);
        Location original = new Location(world, -0.1, 64.25, -2.9, 45, 10);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", original, "", "", "")
                .withSpawned(false));
        command("sel", "Guide");
        command("server", "lobby-2");
        command("server", "bad/name");
        assertEquals("lobby-2", npcs.get(id).targetServer());
        command("center");
        assertEquals(new Location(world, -0.5, 64.25, -2.5, 45, 10), npcs.get(id).location());
        assertEquals("lobby-2", npcs.get(id).copy(UUID.randomUUID(), "Copy").targetServer());
        command("server", "clear");
        assertEquals("", npcs.get(id).targetServer());
    }

    @Test
    void centerUsesLoadedPositionAndRejectsPassengers() throws Exception {
        World world = mock(World.class);
        Location saved = new Location(world, 10, 64, 10);
        Location current = new Location(world, -3.2, 67, 5.9, 80, 15);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", saved, "", "", ""));
        UUID entityId = UUID.randomUUID();
        Entity entity = mock(Entity.class);
        when(entity.getLocation()).thenReturn(current);
        when(entity.getPassengers()).thenReturn(List.of(player), List.of());
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        selections.put(playerId, id);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("center");
            assertEquals(saved, npcs.get(id).location());
            verify(messages).send(player, "navigation-passengers");
            command("center");
            assertEquals(new Location(world, -3.5, 67, 5.5, 80, 15), npcs.get(id).location());
            verify(entity).remove();
        }
    }

    @Test
    void hiddenNameIsNotAppliedWhenNpcSpawns() throws Exception {
        World world = mock(World.class);
        Villager entity = mock(Villager.class);
        when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        when(world.spawnEntity(any(Location.class), eq(EntityType.VILLAGER))).thenReturn(entity);
        field("npcKey", new NamespacedKey("sinnernpc", "npc"));
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", "")
                .withDisplay("Welcome", false).withSpawned(false));
        selections.put(playerId, id);
        command("spawn");
        verify(entity).customName(null);
        verify(entity).setCustomNameVisible(false);
    }

    @Test
    void hidingAndRestoringNameChangesEntityMetadata() throws Exception {
        UUID entityId = UUID.randomUUID();
        Mannequin mannequin = mock(Mannequin.class);
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        net.kyori.adventure.text.Component display = net.kyori.adventure.text.Component.text("Guide");
        when(messages.format("Guide")).thenReturn(display);
        selections.put(playerId, id);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            command("namevisible", "off");
            verify(mannequin).customName(null);
            assertEquals("Guide", npcs.get(id).displayName());
            command("namevisible", "on");
            verify(mannequin).customName(display);
        }
    }

    @Test
    void ridingReportsPermissionAndMountFailures() throws Exception {
        npcs.put(id, npcs.get(id).withFlags(Map.of(NpcDefinition.Flag.RIDABLE, true)));
        Entity entity = mock(Entity.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        NamespacedKey key = new NamespacedKey("sinnernpc", "npc");
        field("npcKey", key);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(entity.getPersistentDataContainer()).thenReturn(data);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        when(entity.getUniqueId()).thenReturn(entityId);
        PlayerInteractEntityEvent event = mock(PlayerInteractEntityEvent.class);
        when(event.getRightClicked()).thenReturn(entity);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        plugin.onInteract(event);
        verify(messages).send(player, "ride-no-permission");
        when(player.hasPermission("sinnernpc.ride")).thenReturn(true);
        when(entity.getPassengers()).thenReturn(java.util.List.of());
        plugin.onInteract(event);
        verify(messages).send(player, "ride-failed");
    }

    @Test
    void teleportCommandsPreserveDataAndRejectCrossWorldRoutes() {
        World world = mock(World.class);
        Location original = new Location(world, 0, 64, 0);
        Location destination = new Location(world, 5, 65, 6);
        NpcDefinition npc = new NpcDefinition(id, EntityType.VILLAGER, "Guide", original, "", "", "")
                .withSpawned(false).withFlags(Map.of(NpcDefinition.Flag.GLOWING, true))
                .withWaypoints(java.util.List.of(new NpcDefinition.Waypoint(original, 10)));
        npcs.put(id, npc);
        command("sel", "Guide");
        when(player.getLocation()).thenReturn(new Location(mock(World.class), 5, 65, 6));
        command("tphere");
        assertEquals(original, npcs.get(id).location());
        verify(messages).send(player, "move-route-world");
        when(player.getLocation()).thenReturn(destination);
        command("tphere");
        assertEquals(destination, npcs.get(id).location());
        assertFalse(npcs.get(id).spawned());
        assertEquals(npc.flags(), npcs.get(id).flags());
        assertEquals(npc.waypoints(), npcs.get(id).waypoints());
        when(player.teleport(destination)).thenReturn(true);
        command("tp");
        verify(player).teleport(destination);
    }

    @Test
    void failedSpawnMoveDoesNotDespawnOrUpdateTheNpc() throws Exception {
        World world = mock(World.class);
        Location original = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", original, "", "", ""));
        UUID entityId = UUID.randomUUID();
        Entity entity = mock(Entity.class);
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(player.getLocation()).thenReturn(new Location(world, 5, 65, 6));
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        doThrow(new IOException("save failed")).when(store).save(any());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("sel", "Guide");
            command("tphere");
            assertEquals(original, npcs.get(id).location());
            verify(entity, never()).remove();
            verify(messages).send(player, "save-failed");
        }
    }

    @Test
    void steeringRequiresBothFlagsAndRiderPermission() throws Exception {
        npcs.put(id, npcs.get(id).withFlags(Map.of(NpcDefinition.Flag.RIDABLE, true)));
        org.bukkit.entity.LivingEntity entity = mock(org.bukkit.entity.LivingEntity.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getPassengers()).thenReturn(List.of(player));
        Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateRiding");
        update.setAccessible(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            update.invoke(plugin);
            verify(player, never()).getCurrentInput();
            npcs.put(id, npcs.get(id).withFlags(Map.of(
                    NpcDefinition.Flag.RIDABLE, true, NpcDefinition.Flag.STEERABLE, true)));
            update.invoke(plugin);
            verify(player, never()).getCurrentInput();
            when(player.hasPermission("sinnernpc.ride")).thenReturn(true);
            org.bukkit.Input input = mock(org.bukkit.Input.class);
            when(player.getCurrentInput()).thenReturn(input);
            when(input.isSneak()).thenReturn(true);
            update.invoke(plugin);
            verify(player).getCurrentInput();
        }
    }

    @Test
    void steeringTemporarilyEnablesMobPhysicsWithoutRestoringGoals() throws Exception {
        npcs.put(id, npcs.get(id).withFlags(Map.of(
                NpcDefinition.Flag.RIDABLE, true, NpcDefinition.Flag.STEERABLE, true)));
        org.bukkit.entity.Mob mob = mock(org.bukkit.entity.Mob.class);
        com.destroystokyo.paper.entity.ai.MobGoals goals = mock(com.destroystokyo.paper.entity.ai.MobGoals.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(mob.isValid()).thenReturn(true);
        when(mob.getPassengers()).thenReturn(List.of(player));
        when(player.hasPermission("sinnernpc.ride")).thenReturn(true);
        org.bukkit.Input input = mock(org.bukkit.Input.class);
        when(player.getCurrentInput()).thenReturn(input);
        when(input.isSneak()).thenReturn(true);
        Method update = SinnerNPCPlugin.class.getDeclaredMethod("updateRiding");
        update.setAccessible(true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mob);
            bukkit.when(Bukkit::getMobGoals).thenReturn(goals);
            update.invoke(plugin);
            update.invoke(plugin);
            verify(goals).removeAllGoals(mob);
            verify(mob).setAI(true);
            when(mob.getPassengers()).thenReturn(List.of());
            update.invoke(plugin);
            verify(mob).setAI(false);
        }
    }

    @Test
    void copyRetainsSettingsButUsesIndependentIdentityAndMutableData() {
        World world = mock(World.class);
        Location spawn = new Location(world, 0, 64, 0);
        Location waypoint = new Location(world, 3, 64, 0);
        ItemStack originalItem = mock(ItemStack.class);
        ItemStack copiedItem = mock(ItemStack.class);
        when(originalItem.clone()).thenReturn(copiedItem);
        NpcDefinition source = new NpcDefinition(id, EntityType.PLAYER, "Guide", spawn, "", "", "")
                .withSignedSkin("dGV4dHVyZQ==", "c2ln")
                .withEquipment(Map.of(EquipmentSlot.HAND, originalItem))
                .withWaypoints(java.util.List.of(new NpcDefinition.Waypoint(waypoint, 20)))
                .withFlags(Map.of(NpcDefinition.Flag.GLOWING, true)).withSpawned(false);
        npcs.put(id, source);
        command("sel", "Guide");
        command("copy", "Guide", "Twin");
        UUID copyId = selections.get(playerId);
        NpcDefinition copied = npcs.get(copyId);
        assertEquals(2, npcs.size());
        assertEquals("Guide Twin", copied.name());
        assertEquals("Guide Twin", copied.displayName());
        assertEquals(source.signedSkin(), copied.signedSkin());
        assertEquals(source.flags(), copied.flags());
        assertEquals(source.waypoints(), copied.waypoints());
        assertNotSame(source.location(), copied.location());
        assertNotSame(source.waypoints().getFirst().location(), copied.waypoints().getFirst().location());
        assertEquals(copiedItem, copied.equipment().get(EquipmentSlot.HAND));
        assertFalse(copied.spawned());
        command("copy", "Guide");
        assertEquals(2, npcs.size());
        verify(messages).send(player, "duplicate-name");
    }

    @Test
    void copyRollsBackSpawnIfSavingFails() throws Exception {
        World world = mock(World.class);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        when(entity.getUniqueId()).thenReturn(entityId);
        when(entity.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class));
        when(world.spawnEntity(any(Location.class), eq(EntityType.VILLAGER))).thenReturn(entity);
        field("npcKey", new NamespacedKey("sinnernpc", "npc"));
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        doThrow(new IOException("save failed")).when(store).save(any());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            command("sel", "Guide");
            command("copy", "Twin");
            assertEquals(1, npcs.size());
            assertEquals(id, selections.get(playerId));
            verify(entity).remove();
            verify(messages).send(player, "save-failed");
        }
    }

    @Test
    void typeChangesRequireClearingIncompatibleSettings() {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        NpcDefinition playerNpc = new NpcDefinition(id, EntityType.PLAYER, "Guide", origin, "", "", "")
                .withSignedSkin("dGV4dHVyZQ==", "c2ln").withSpawned(false);
        npcs.put(id, playerNpc);
        command("sel", "Guide");
        command("type", "villager");
        assertEquals(EntityType.PLAYER, npcs.get(id).type());
        verify(messages).send(player, "type-clear-skin");
        command("skin", "clear");
        command("type", "villager");
        assertEquals(EntityType.VILLAGER, npcs.get(id).type());
        assertFalse(npcs.get(id).spawned());
        command("age", "-24000", "locked");
        command("type", "player");
        assertEquals(EntityType.VILLAGER, npcs.get(id).type());
        verify(messages).send(player, "type-clear-age");
        command("age", "clear");
        assertNull(npcs.get(id).ageSettings());
        command("type", "player");
        assertEquals(EntityType.PLAYER, npcs.get(id).type());
        assertEquals(id, npcs.get(id).id());
    }

    @Test
    void typeChangesPreserveRoutesRatherThanSilentlyDroppingThem() {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", origin, "", "", "")
                .withWaypoints(java.util.List.of(new NpcDefinition.Waypoint(origin, 0))).withSpawned(false));
        command("sel", "Guide");
        command("type", "armor_stand");
        assertEquals(EntityType.VILLAGER, npcs.get(id).type());
        assertEquals(1, npcs.get(id).waypoints().size());
        verify(messages).send(player, "type-clear-route");
    }

    @Test
    void typeChangeReportsIfItsSavedNpcCannotSpawn() {
        World world = mock(World.class);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        npcs.put(id, new NpcDefinition(id, EntityType.PLAYER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        when(world.spawnEntity(any(Location.class), eq(EntityType.VILLAGER)))
                .thenThrow(new IllegalArgumentException("cannot spawn"));
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        command("sel", "Guide");
        command("type", "villager");
        assertEquals(EntityType.VILLAGER, npcs.get(id).type());
        verify(messages).send(player, "changed-spawn-failed");
    }

    @Test
    void routeCommandsSavePointsAndRejectDifferentWorlds() {
        World world = mock(World.class);
        Location point = new Location(world, 4, 64, 5);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        when(player.getLocation()).thenReturn(point);
        command("sel", "Guide");
        command("route", "add", "1728001");
        assertTrue(npcs.get(id).waypoints().isEmpty());
        verify(messages).send(player, "route-delay");
        command("route", "add");
        assertEquals(java.util.List.of(new NpcDefinition.Waypoint(point, 0)), npcs.get(id).waypoints());
        command("route", "mode", "reverse");
        assertTrue(npcs.get(id).reverseRoute());
        command("route", "list");
        verify(messages).send(player, "route-list", "count", "1", "mode", "reverse");
        command("route", "remove", "2");
        assertEquals(1, npcs.get(id).waypoints().size());
        verify(messages).send(player, "route-invalid-index");
        command("route", "remove", "1");
        assertTrue(npcs.get(id).waypoints().isEmpty());
        command("route", "add");
        when(player.getLocation()).thenReturn(new Location(mock(World.class), 5, 64, 5));
        command("route", "add", "2");
        assertEquals(1, npcs.get(id).waypoints().size());
        verify(messages).send(player, "world-mismatch");
        command("route", "clear");
        assertTrue(npcs.get(id).waypoints().isEmpty());
        command("route", "start");
        verify(messages).send(player, "route-unavailable");
    }

    @Test
    void routeStartsAndAdvancesAfterReachingEachPoint() throws Exception {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        Location first = new Location(world, 5, 64, 0);
        Location second = new Location(world, 10, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", origin, "", "", ""));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getWorld()).thenReturn(world);
        when(entity.getLocation()).thenReturn(origin);
        Pathfinder pathfinder = mock(Pathfinder.class);
        when(entity.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.moveTo(any(Location.class))).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(BukkitTask.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            command("sel", "Guide");
            when(player.getLocation()).thenReturn(first);
            command("route", "add", "2");
            when(player.getLocation()).thenReturn(second);
            command("route", "add");
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updatePatrols");
            update.setAccessible(true);
            update.invoke(plugin);
            verify(pathfinder).moveTo(first);
            ArgumentCaptor<Runnable> job = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(any(Plugin.class), job.capture(), anyLong(), anyLong());
            when(entity.getLocation()).thenReturn(first);
            job.getValue().run();
            update.invoke(plugin);
            update.invoke(plugin);
            verify(pathfinder, never()).moveTo(second);
            update.invoke(plugin);
            verify(pathfinder).moveTo(second);
            ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(2)).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
            when(entity.getLocation()).thenReturn(second);
            jobs.getAllValues().get(1).run();
            update.invoke(plugin);
            verify(pathfinder, times(2)).moveTo(first);
            command("route", "stop");
            verify(pathfinder).stopPathfinding();
            update.invoke(plugin);
            verify(scheduler, times(3)).runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong());
            assertEquals(2, npcs.get(id).waypoints().size());
        }
    }

    @Test
    void guidedNavigationFollowsConnectionsAndStopsAtDestination() throws Exception {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Location first = new Location(world, 0, 64, 0);
        Location second = new Location(world, 4, 64, 0);
        Location third = new Location(world, 8, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", first, "", "", "")
                .withWaypoints(List.of(new NpcDefinition.Waypoint(first, 0),
                        new NpcDefinition.Waypoint(second, 0), new NpcDefinition.Waypoint(third, 0))));
        selections.put(playerId, id);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getWorld()).thenReturn(world);
        when(entity.getLocation()).thenReturn(first);
        Pathfinder pathfinder = mock(Pathfinder.class);
        when(entity.getPathfinder()).thenReturn(pathfinder);
        Pathfinder.PathResult pathSecond = mock(Pathfinder.PathResult.class);
        Pathfinder.PathResult pathThird = mock(Pathfinder.PathResult.class);
        when(pathfinder.findPath(second)).thenReturn(pathSecond);
        when(pathfinder.findPath(third)).thenReturn(pathThird);
        when(pathSecond.canReachFinalPoint()).thenReturn(true);
        when(pathThird.canReachFinalPoint()).thenReturn(true);
        when(pathSecond.getFinalPoint()).thenReturn(second);
        when(pathThird.getFinalPoint()).thenReturn(third);
        when(pathSecond.getPoints()).thenReturn(List.of(second));
        when(pathThird.getPoints()).thenReturn(List.of(third));
        when(pathfinder.moveTo(pathSecond)).thenReturn(true);
        when(pathfinder.moveTo(pathThird)).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(BukkitTask.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            command("guide", "connect", "1", "2");
            command("guide", "go", "3");
            verify(messages).send(player, "guide-unreachable");
            command("guide", "connect", "2", "3");
            assertTrue(complete("guide", "connect", "1", "").containsAll(List.of("2", "3")));
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
            command("guide", "go", "3");
            verify(messages).send(player, "guide-unloaded");
            verify(pathfinder, never()).moveTo(any(Pathfinder.PathResult.class));
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            command("guide", "go", "3");
            verify(messages).send(player, "guide-started");
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updatePatrols");
            update.setAccessible(true);
            update.invoke(plugin);
            update.invoke(plugin);
            verify(pathfinder).moveTo(pathSecond);
            ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
            when(entity.getLocation()).thenReturn(second);
            jobs.getValue().run();
            update.invoke(plugin);
            verify(pathfinder).moveTo(pathThird);
            jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(2)).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
            when(entity.getLocation()).thenReturn(third);
            jobs.getAllValues().get(1).run();
            update.invoke(plugin);
            verify(messages).send(player, "guide-arrived");
            command("route", "remove", "2");
            assertTrue(npcs.get(id).waypoints().stream().allMatch(point -> point.links().isEmpty()));
        }
    }

    @Test
    void reverseRoutesTraverseBackwardsAfterTheLastPoint() throws Exception {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        Location first = new Location(world, 5, 64, 0);
        Location second = new Location(world, 10, 64, 0);
        Location third = new Location(world, 15, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", origin, "", "", "")
                .withWaypoints(java.util.List.of(new NpcDefinition.Waypoint(first, 0),
                        new NpcDefinition.Waypoint(second, 0), new NpcDefinition.Waypoint(third, 0)))
                .withRouteReverse(true));
        Villager entity = mock(Villager.class);
        UUID entityId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(entity.isValid()).thenReturn(true);
        when(entity.getWorld()).thenReturn(world);
        when(entity.getLocation()).thenReturn(origin);
        Pathfinder pathfinder = mock(Pathfinder.class);
        when(entity.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.moveTo(any(Location.class))).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(BukkitTask.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            command("sel", "Guide");
            command("route", "start");
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updatePatrols");
            update.setAccessible(true);
            Location[] sequence = {first, second, third, second};
            for (int i = 0; i < sequence.length; i++) {
                update.invoke(plugin);
                ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
                verify(scheduler, times(i + 1)).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
                when(entity.getLocation()).thenReturn(sequence[i]);
                jobs.getAllValues().get(i).run();
            }
            verify(pathfinder, times(2)).moveTo(second);
            verify(pathfinder).moveTo(third);
        }
    }

    @Test
    void playerModelRouteUsesAndCleansUpItsNavigationCarrier() throws Exception {
        World world = mock(World.class);
        Location origin = new Location(world, 0, 64, 0);
        Location target = new Location(world, 5, 64, 0);
        npcs.put(id, new NpcDefinition(id, EntityType.PLAYER, "Guide", origin, "", "", ""));
        Mannequin mannequin = mock(Mannequin.class);
        WanderingTrader carrier = mock(WanderingTrader.class);
        UUID entityId = UUID.randomUUID();
        UUID carrierId = UUID.randomUUID();
        field("spawned", new LinkedHashMap<>(Map.of(id, entityId)));
        when(mannequin.isValid()).thenReturn(true);
        when(mannequin.getWorld()).thenReturn(world);
        when(mannequin.getLocation()).thenReturn(origin);
        when(mannequin.teleport(any(Location.class))).thenReturn(true);
        when(carrier.getUniqueId()).thenReturn(carrierId);
        when(carrier.isValid()).thenReturn(true);
        when(carrier.isOnGround()).thenReturn(true);
        when(carrier.getLocation()).thenReturn(target);
        when(world.spawn(any(Location.class), eq(WanderingTrader.class),
                org.mockito.ArgumentMatchers.<Consumer<WanderingTrader>>any())).thenReturn(carrier);
        Pathfinder pathfinder = mock(Pathfinder.class);
        Pathfinder.PathResult path = mock(Pathfinder.PathResult.class);
        when(carrier.getPathfinder()).thenReturn(pathfinder);
        when(pathfinder.findPath(target)).thenReturn(path);
        when(path.canReachFinalPoint()).thenReturn(true);
        when(path.getFinalPoint()).thenReturn(target);
        when(pathfinder.moveTo(path)).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskTimer(any(Plugin.class), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(BukkitTask.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(mannequin);
            bukkit.when(() -> Bukkit.getEntity(carrierId)).thenReturn(carrier);
            bukkit.when(Bukkit::getMobGoals).thenReturn(mock(MobGoals.class));
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            command("sel", "Guide");
            when(player.getLocation()).thenReturn(target);
            command("route", "add");
            Method update = SinnerNPCPlugin.class.getDeclaredMethod("updatePatrols");
            update.setAccessible(true);
            update.invoke(plugin);
            ArgumentCaptor<Runnable> jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
            jobs.getValue().run();
            jobs = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(2)).runTaskTimer(any(Plugin.class), jobs.capture(), anyLong(), anyLong());
            when(mannequin.getLocation()).thenReturn(target);
            jobs.getAllValues().get(1).run();
            verify(mannequin).teleport(target);
            verify(carrier).remove();
        }
    }

    @Test
    void unloadingTheCurrentChunkCleansUpAnNpcAwayFromItsSpawn() throws Exception {
        World world = mock(World.class);
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(world, 0, 64, 0), "", "", ""));
        Entity entity = mock(Entity.class);
        UUID entityId = UUID.randomUUID();
        Map<UUID, UUID> active = new LinkedHashMap<>(Map.of(id, entityId));
        field("spawned", active);
        when(entity.getWorld()).thenReturn(world);
        when(entity.getLocation()).thenReturn(new Location(world, 33, 64, 0));
        Chunk chunk = mock(Chunk.class);
        when(chunk.getX()).thenReturn(2);
        ChunkUnloadEvent event = mock(ChunkUnloadEvent.class);
        when(event.getWorld()).thenReturn(world);
        when(event.getChunk()).thenReturn(chunk);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getEntity(entityId)).thenReturn(entity);
            plugin.onChunkUnload(event);
            verify(entity).remove();
            assertTrue(active.isEmpty());
            ArgumentCaptor<Runnable> retry = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), retry.capture());
            retry.getValue().run();
            assertTrue(active.isEmpty());
        }
    }

    @Test
    void migrationPreviewsGuardsCitizensBacksUpAndSkipsRepeatedImports() throws Exception {
        World world = mock(World.class);
        Server server = mock(Server.class);
        PluginManager manager = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(server.getPluginManager()).thenReturn(manager);
        Path imports = Files.createDirectories(directory.resolve("citizens-import"));
        Path source = imports.resolve("saves.yml");
        byte[] bytes = """
                npc:
                  '1':
                    name: Migrated
                    uuid: 12345678-1234-1234-1234-123456789abc
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: 1, y: 70, z: 2}
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(source, bytes);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            command("migrate", "citizens", "preview");
            assertEquals(1, npcs.size());
            verify(store, never()).save(any());
            when(manager.isPluginEnabled("Citizens")).thenReturn(true);
            command("migrate", "citizens", "import", "--partial");
            assertFalse(Files.exists(imports.resolve("backups")));
            when(manager.isPluginEnabled("Citizens")).thenReturn(false);
            command("migrate", "citizens", "import", "--partial");
            assertEquals(2, npcs.size());
            try (var backups = Files.list(imports.resolve("backups"))) {
                assertArrayEquals(bytes, Files.readAllBytes(backups.findFirst().orElseThrow()));
            }
            assertArrayEquals(bytes, Files.readAllBytes(source));
            command("migrate", "citizens", "import", "--partial");
            assertEquals(2, npcs.size());
            verify(messages).send(player, "migration-empty");
        }
    }

    @Test
    void failedMigrationSaveKeepsExistingNpcsAndSourceBackup() throws Exception {
        World world = mock(World.class);
        Server server = mock(Server.class);
        PluginManager manager = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        when(server.getPluginManager()).thenReturn(manager);
        Path imports = Files.createDirectories(directory.resolve("citizens-import"));
        byte[] source = """
                npc:
                  '1':
                    name: Migrated
                    traits:
                      type: PLAYER
                      spawned: true
                      location: {world: world, x: 1, y: 70, z: 2}
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(imports.resolve("saves.yml"), source);
        doThrow(new IOException("save failed")).when(store).save(any());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            command("migrate", "citizens", "import", "--partial");
        }
        assertEquals(1, npcs.size());
        try (var backups = Files.list(imports.resolve("backups"))) {
            assertArrayEquals(source, Files.readAllBytes(backups.findFirst().orElseThrow()));
        }
        verify(messages).send(player, "migration-failed");
    }
}
