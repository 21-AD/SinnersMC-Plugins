package dev.sinnernpc;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcEditMenuTest {
    @Test
    void editorProtectsInventoryAndDispatchesBoundNpcActionsAfterTheClick() {
        UUID id = UUID.randomUUID();
        Map<UUID, NpcDefinition> npcs = new LinkedHashMap<>();
        npcs.put(id, new NpcDefinition(id, EntityType.VILLAGER, "Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        NpcMessages messages = mock(NpcMessages.class, invocation -> invocation.getMethod().getName().equals("component")
                ? Component.text("test") : org.mockito.Mockito.RETURNS_DEFAULTS.answer(invocation));
        SinnerNPCPlugin plugin = mock(SinnerNPCPlugin.class);
        PluginCommand action = mock(PluginCommand.class);
        when(plugin.getCommand("sinnernpc")).thenReturn(action);
        NpcEditMenu menu = new NpcEditMenu(plugin, npcs, messages);
        Player player = mock(Player.class);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true);
        when(player.isOnline()).thenReturn(true);
        Inventory inventory = mock(Inventory.class);
        AtomicReference<InventoryHolder> holder = new AtomicReference<>();
        when(inventory.getHolder(false)).thenAnswer(ignored -> holder.get());
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(inventory);
        when(player.getOpenInventory()).thenReturn(view);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        ItemMeta meta = mock(ItemMeta.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
                MockedConstruction<ItemStack> items = mockConstruction(ItemStack.class,
                        (item, context) -> when(item.getItemMeta()).thenReturn(meta))) {
            bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(27), any(Component.class)))
                    .thenAnswer(invocation -> {
                        holder.set(invocation.getArgument(0));
                        return inventory;
                    });
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            menu.open(player, id);
            InventoryClickEvent click = mock(InventoryClickEvent.class);
            when(click.getView()).thenReturn(view);
            when(click.getWhoClicked()).thenReturn(player);
            when(click.getClickedInventory()).thenReturn(inventory);
            when(click.getClick()).thenReturn(ClickType.LEFT);
            when(click.getRawSlot()).thenReturn(0);
            menu.onClick(click);
            verify(click).setCancelled(true);
            verify(action, never()).execute(any(), any(), any());
            ArgumentCaptor<Runnable> tasks = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), tasks.capture());
            tasks.getValue().run();
            verify(action).execute(eq(player), eq("sinnernpc"),
                    aryEq(new String[] {"namevisible", id.toString(), "off"}));

            when(click.getRawSlot()).thenReturn(9);
            when(click.getClick()).thenReturn(ClickType.RIGHT);
            when(click.isRightClick()).thenReturn(true);
            menu.onClick(click);
            tasks = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(2)).runTask(eq(plugin), tasks.capture());
            tasks.getAllValues().get(1).run();
            verify(action).execute(eq(player), eq("sinnernpc"),
                    aryEq(new String[] {"gear", id.toString(), "hand", "clear"}));
            when(click.getRawSlot()).thenReturn(7);
            when(click.getClick()).thenReturn(ClickType.LEFT);
            when(click.isRightClick()).thenReturn(false);
            menu.onClick(click);
            tasks = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(3)).runTask(eq(plugin), tasks.capture());
            tasks.getAllValues().get(2).run();
            verify(action).execute(eq(player), eq("sinnernpc"),
                    aryEq(new String[] {"flag", id.toString(), "ridable", "on"}));
            when(click.getRawSlot()).thenReturn(8);
            menu.onClick(click);
            tasks = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler, times(4)).runTask(eq(plugin), tasks.capture());
            tasks.getAllValues().get(3).run();
            verify(action).execute(eq(player), eq("sinnernpc"),
                    aryEq(new String[] {"flag", id.toString(), "steerable", "on"}));
            when(click.getClick()).thenReturn(ClickType.NUMBER_KEY);
            menu.onClick(click);
            verify(scheduler, times(4)).runTask(eq(plugin), any(Runnable.class));

            InventoryDragEvent drag = mock(InventoryDragEvent.class);
            when(drag.getView()).thenReturn(view);
            menu.onDrag(drag);
            verify(drag).setCancelled(true);
        }
    }

    @Test
    void permissionRevocationPreventsAQueuedAction() {
        UUID id = UUID.randomUUID();
        Map<UUID, NpcDefinition> npcs = Map.of(id, new NpcDefinition(id, EntityType.PLAYER, "Guide",
                new Location(mock(World.class), 0, 64, 0), "", "", ""));
        NpcMessages messages = mock(NpcMessages.class, invocation -> invocation.getMethod().getName().equals("component")
                ? Component.text("test") : org.mockito.Mockito.RETURNS_DEFAULTS.answer(invocation));
        SinnerNPCPlugin plugin = mock(SinnerNPCPlugin.class);
        PluginCommand action = mock(PluginCommand.class);
        when(plugin.getCommand("sinnernpc")).thenReturn(action);
        NpcEditMenu menu = new NpcEditMenu(plugin, npcs, messages);
        Player player = mock(Player.class);
        when(player.hasPermission("sinnernpc.admin")).thenReturn(true, false);
        when(player.isOnline()).thenReturn(true);
        Inventory inventory = mock(Inventory.class);
        AtomicReference<InventoryHolder> holder = new AtomicReference<>();
        when(inventory.getHolder(false)).thenAnswer(ignored -> holder.get());
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(inventory);
        when(player.getOpenInventory()).thenReturn(view);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        ItemMeta meta = mock(ItemMeta.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
                MockedConstruction<ItemStack> items = mockConstruction(ItemStack.class,
                        (item, context) -> when(item.getItemMeta()).thenReturn(meta))) {
            bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(27), any(Component.class)))
                    .thenAnswer(invocation -> {
                        holder.set(invocation.getArgument(0));
                        return inventory;
                    });
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            menu.open(player, id);
            InventoryClickEvent click = mock(InventoryClickEvent.class);
            when(click.getView()).thenReturn(view);
            when(click.getWhoClicked()).thenReturn(player);
            when(click.getClickedInventory()).thenReturn(inventory);
            when(click.getClick()).thenReturn(ClickType.LEFT);
            when(click.getRawSlot()).thenReturn(1);
            menu.onClick(click);
            ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTask(eq(plugin), task.capture());
            task.getValue().run();
            verify(action, never()).execute(any(), any(), any());
        }
    }
}
