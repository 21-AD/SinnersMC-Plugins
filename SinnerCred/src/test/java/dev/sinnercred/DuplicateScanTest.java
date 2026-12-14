package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DuplicateScanTest {
    @Test
    void reportsAndReducesDuplicateItemsInAStack() throws Exception {
        SinnerCredPlugin plugin = mock(SinnerCredPlugin.class, CALLS_REAL_METHODS);
        doReturn("SinnerCred").when(plugin).getName();
        io.papermc.paper.plugin.configuration.PluginMeta pluginMeta = mock(io.papermc.paper.plugin.configuration.PluginMeta.class);
        when(pluginMeta.namespace()).thenReturn("sinnercred");
        doReturn(pluginMeta).when(plugin).getPluginMeta();
        doNothing().when(plugin).saveCreditRecords();
        UUID owner = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var records = new HashMap<String, SinnerCredPlugin.CreditTokenRecord>();
        records.put(id, new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 5, "",
            1, 0, "ACTIVE", "withdraw", "Owner", "", "", "", 1));
        field(plugin, "creditRecords", records);
        DuplicateMonitor monitor = mock(DuplicateMonitor.class);
        field(plugin, "duplicateMonitor", monitor);
        java.util.logging.Logger logger = java.util.logging.Logger.getAnonymousLogger();
        doReturn(logger).when(plugin).getLogger();

        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        Inventory ender = mock(Inventory.class);
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getLocation()).thenReturn(new Location(world, 1, 2, 3));
        when(player.getName()).thenReturn("Owner");
        when(player.getUniqueId()).thenReturn(owner);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getEnderChest()).thenReturn(ender);
        when(inventory.getSize()).thenReturn(1);
        ItemStack stack = mock(ItemStack.class);
        ItemStack single = mock(ItemStack.class);
        ItemMeta meta = mock(ItemMeta.class);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(inventory.getItem(0)).thenReturn(stack);
        Material material = mock(Material.class);
        when(material.isAir()).thenReturn(false);
        when(stack.getType()).thenReturn(material);
        when(stack.hasItemMeta()).thenReturn(true);
        when(stack.getItemMeta()).thenReturn(meta);
        when(stack.getAmount()).thenReturn(2);
        when(stack.clone()).thenReturn(single);
        when(meta.getPersistentDataContainer()).thenReturn(data);
        when(data.has(any(NamespacedKey.class), eq(PersistentDataType.STRING))).thenReturn(true);
        when(data.get(any(NamespacedKey.class), eq(PersistentDataType.STRING))).thenReturn(id);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player));
            bukkit.when(Bukkit::getWorlds).thenReturn(List.of());
            Method scan = SinnerCredPlugin.class.getDeclaredMethod("scanDuplicateCreditItems");
            scan.setAccessible(true);
            scan.invoke(plugin);
        }
        verify(monitor).observe(eq(id), contains("2 at Owner"), eq(Set.of(owner)), eq(2));
        verify(single).setAmount(1);
        verify(inventory).setItem(0, single);
        verify(monitor).finishScan(Set.of(id));
    }

    private void field(Object target, String name, Object value) throws Exception {
        Field field = SinnerCredPlugin.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
