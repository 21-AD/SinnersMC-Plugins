package dev.sinnernpc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
    private final NpcMessages messages;

    NpcMenu(Map<UUID, NpcDefinition> npcs, NpcMessages messages) {
        this.npcs = npcs;
        this.messages = messages;
    }

    public void open(Player player, int page) {
        List<NpcDefinition> entries = new ArrayList<>(npcs.values());
        int lastPage = Math.max(0, (entries.size() - 1) / PAGE_SIZE);
        int selectedPage = Math.clamp(page, 0, lastPage);
        int start = selectedPage * PAGE_SIZE;
        List<UUID> ids = entries.stream().skip(start).limit(PAGE_SIZE).map(NpcDefinition::id).toList();
        MenuHolder holder = new MenuHolder(selectedPage, ids);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                messages.component("menu-title", "page", Integer.toString(selectedPage + 1)));
        holder.inventory = inventory;
        for (int i = 0; i < ids.size(); i++) {
            NpcDefinition npc = npcs.get(ids.get(i));
            ItemStack item = new ItemStack(Material.NAME_TAG);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(messages.component("menu-item-name", "name", npc.name()));
            meta.lore(List.of(messages.component("menu-item-type", "type", npc.type().name()),
                    messages.component("menu-item-id", "id", npc.id().toString()),
                    messages.component("menu-item-lore")));
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
        if (selectedPage > 0) {
            inventory.setItem(45, button(Material.ARROW, "menu-previous"));
        }
        if (selectedPage < lastPage) {
            inventory.setItem(53, button(Material.ARROW, "menu-next"));
        }
        player.openInventory(inventory);
    }

    private ItemStack button(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(messages.component(name));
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
                messages.send(player, "menu-missing");
                open(player, holder.page);
            } else if (!player.teleport(npc.location())) {
                messages.send(player, "menu-teleport-failed");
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
