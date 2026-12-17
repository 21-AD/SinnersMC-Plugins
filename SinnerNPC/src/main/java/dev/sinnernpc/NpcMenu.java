package dev.sinnernpc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

public final class NpcMenu implements Listener {
    private static final int PAGE_SIZE = 45;
    private final Map<UUID, NpcDefinition> npcs;

    public NpcMenu(Map<UUID, NpcDefinition> npcs) {
        this.npcs = npcs;
    }

    public void open(Player player, int page) {
        List<NpcDefinition> entries = new ArrayList<>(npcs.values());
        int lastPage = Math.max(0, (entries.size() - 1) / PAGE_SIZE);
        int selectedPage = Math.clamp(page, 0, lastPage);
        int start = selectedPage * PAGE_SIZE;
        List<UUID> ids = entries.stream().skip(start).limit(PAGE_SIZE).map(NpcDefinition::id).toList();
        MenuHolder holder = new MenuHolder(selectedPage, ids);
        Inventory inventory = Bukkit.createInventory(holder, 54, Component.text("SinnerNPC - " + (selectedPage + 1)));
        holder.inventory = inventory;
        for (int i = 0; i < ids.size(); i++) {
            NpcDefinition npc = npcs.get(ids.get(i));
            ItemStack item = new ItemStack(Material.NAME_TAG);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(npc.name()));
            meta.lore(List.of(Component.text(npc.type().name()), Component.text(npc.id().toString()),
                    Component.text("Click to teleport to this NPC.")));
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
        if (selectedPage > 0) {
            inventory.setItem(45, button(Material.ARROW, "Previous page"));
        }
        if (selectedPage < lastPage) {
            inventory.setItem(53, button(Material.ARROW, "Next page"));
        }
        player.openInventory(inventory);
    }

    private ItemStack button(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof MenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.hasPermission("sinnernpc.admin")
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == 45 && holder.page > 0) {
            open(player, holder.page - 1);
        } else if (slot == 53 && npcs.size() > (holder.page + 1) * PAGE_SIZE) {
            open(player, holder.page + 1);
        } else if (slot >= 0 && slot < holder.ids.size()) {
            NpcDefinition npc = npcs.get(holder.ids.get(slot));
            if (npc == null) {
                player.sendMessage("[SinnerNPC] This NPC no longer exists.");
                open(player, holder.page);
            } else if (!player.teleport(npc.location())) {
                player.sendMessage("[SinnerNPC] Teleport failed.");
            } else {
                player.closeInventory();
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof MenuHolder) {
            event.setCancelled(true);
        }
    }

    private static final class MenuHolder implements InventoryHolder {
        private final int page;
        private final List<UUID> ids;
        private Inventory inventory;

        private MenuHolder(int page, List<UUID> ids) {
            this.page = page;
            this.ids = ids;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
