package dev.sinnernpc;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcMenuTest {
    @Test
    void menuProtectsItemsAndTeleportsToSelectedNpc() {
        UUID id = UUID.randomUUID();
        Location destination = new Location(mock(World.class), 1, 70, 2);
        Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide", destination, "", "", ""));
        NpcMessages messages = mock(NpcMessages.class, invocation -> invocation.getMethod().getName().equals("component")
                ? Component.text("test") : org.mockito.Mockito.RETURNS_DEFAULTS.answer(invocation));
        NpcMenu menu = new NpcMenu(npcs, messages);
        Player player = mock(Player.class);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        when(player.teleport(destination)).thenReturn(true);
        Inventory inventory = mock(Inventory.class);
        AtomicReference<InventoryHolder> holder = new AtomicReference<>();
        when(inventory.getHolder(false)).thenAnswer(ignored -> holder.get());
        ItemMeta meta = mock(ItemMeta.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
                MockedConstruction<ItemStack> items = mockConstruction(ItemStack.class,
                        (item, context) -> when(item.getItemMeta()).thenReturn(meta))) {
            bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(54), any(Component.class)))
                    .thenAnswer(invocation -> {
                        holder.set(invocation.getArgument(0));
                        return inventory;
                    });
            menu.open(player, 0);
            InventoryView view = mock(InventoryView.class);
            when(view.getTopInventory()).thenReturn(inventory);
            InventoryClickEvent click = mock(InventoryClickEvent.class);
            when(click.getView()).thenReturn(view);
            when(click.getWhoClicked()).thenReturn(player);
            when(click.getClickedInventory()).thenReturn(inventory);
            when(click.getRawSlot()).thenReturn(0);
            menu.onClick(click);
            verify(click).setCancelled(true);
            verify(player).teleport(destination);
            InventoryDragEvent drag = mock(InventoryDragEvent.class);
            when(drag.getView()).thenReturn(view);
            menu.onDrag(drag);
            verify(drag).setCancelled(true);
        }
    }

    @Test
    void missingNpcDoesNotTeleport() {
        Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
        UUID id = UUID.randomUUID();
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(mock(World.class), 1, 70, 2), "", "", ""));
        NpcMessages messages = mock(NpcMessages.class, invocation -> invocation.getMethod().getName().equals("component")
                ? Component.text("test") : org.mockito.Mockito.RETURNS_DEFAULTS.answer(invocation));
        NpcMenu menu = new NpcMenu(npcs, messages);
        Player player = mock(Player.class);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        Inventory inventory = mock(Inventory.class);
        AtomicReference<InventoryHolder> holder = new AtomicReference<>();
        when(inventory.getHolder(false)).thenAnswer(ignored -> holder.get());
        ItemMeta meta = mock(ItemMeta.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
                MockedConstruction<ItemStack> items = mockConstruction(ItemStack.class,
                        (item, context) -> when(item.getItemMeta()).thenReturn(meta))) {
            bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(54), any(Component.class)))
                    .thenAnswer(invocation -> {
                        holder.set(invocation.getArgument(0));
                        return inventory;
                    });
            menu.open(player, 0);
            npcs.clear();
            InventoryView view = mock(InventoryView.class);
            when(view.getTopInventory()).thenReturn(inventory);
            InventoryClickEvent click = mock(InventoryClickEvent.class);
            when(click.getView()).thenReturn(view);
            when(click.getWhoClicked()).thenReturn(player);
            when(click.getClickedInventory()).thenReturn(inventory);
            when(click.getRawSlot()).thenReturn(0);
            menu.onClick(click);
            verify(messages).send(player, "menu-missing");
            verify(player, org.mockito.Mockito.never()).teleport(any(Location.class));
        }
    }
}
