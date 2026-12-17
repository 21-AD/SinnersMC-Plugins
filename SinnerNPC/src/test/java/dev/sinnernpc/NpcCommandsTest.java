package dev.sinnernpc;

import dev.sinnernpc.hook.HookManager;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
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

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(SinnerNPCPlugin.class, CALLS_REAL_METHODS);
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
        field("spawned", new LinkedHashMap<>());
        field("walking", new LinkedHashMap<>());
        field("navigationCarriers", new LinkedHashMap<>());
        field("hooks", new HookManager());
        field("store", mock(NpcStore.class));
        field("messages", messages);
    }

    private void field(String name, Object value) throws Exception {
        Field field = SinnerNPCPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(plugin, value);
    }

    private void command(String... args) {
        assertTrue(plugin.onCommand(player, null, "snpc", args));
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
}
