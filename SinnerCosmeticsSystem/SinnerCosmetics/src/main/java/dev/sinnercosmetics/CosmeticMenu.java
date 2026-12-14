package dev.sinnercosmetics;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CosmeticMenu implements Listener {
    private enum Page {
        MAIN,
        SUBSECTIONS,
        ITEMS
    }

    private static final class Holder implements InventoryHolder {
        private final Page page;
        private final CosmeticDefinition.Category category;
        private final String subsection;
        private final int pageNumber;
        private Inventory inventory;

        private Holder(Page page, CosmeticDefinition.Category category, String subsection, int pageNumber) {
            this.page = page;
            this.category = category;
            this.subsection = subsection;
            this.pageNumber = pageNumber;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int[] CATEGORY_SLOTS = {10, 12, 14, 16};
    private static final int[] SUBSECTION_SLOTS = {20, 22, 24, 29, 31, 33, 38, 40, 42};
    private final SinnerCosmeticsPlugin plugin;
    private final NamespacedKey ticketKey;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    CosmeticMenu(SinnerCosmeticsPlugin plugin) {
        this.plugin = plugin;
        ticketKey = new NamespacedKey(plugin, "ticket-skin");
    }

    void open(Player player) {
        Holder holder = new Holder(Page.MAIN, null, null, 0);
        Inventory inventory = newInventory(holder, "");
        fill(inventory);
        CosmeticDefinition.Category[] categories = CosmeticDefinition.Category.values();
        for (int i = 0; i < categories.length; i++) {
            CosmeticDefinition.Category category = categories[i];
            ItemStack icon = categoryIcon(category);
            decorateButton(icon, categoryName(category), List.of("<gray>Browse " + categoryName(category)));
            inventory.setItem(CATEGORY_SLOTS[i], icon);
        }
        player.openInventory(inventory);
    }

    private void openSubsections(Player player, CosmeticDefinition.Category category) {
        Holder holder = new Holder(Page.SUBSECTIONS, category, null, 0);
        Inventory inventory = newInventory(holder, categoryName(category) + " - Categories");
        fill(inventory);
        List<String> subsections = plugin.catalog().subsections(category);
        int index = 0;
        for (String subsection : subsections) {
            if (index >= SUBSECTION_SLOTS.length) {
                break;
            }
            ItemStack icon = subsectionIcon(category, subsection);
            decorateButton(icon, subsection, List.of("<gray>View " + subsection));
            inventory.setItem(SUBSECTION_SLOTS[index++], icon);
        }
        inventory.setItem(49, navigationItem(Material.ARROW, "<yellow>Back"));
        player.openInventory(inventory);
    }

    private void openItems(Player player, CosmeticDefinition.Category category, String subsection, int page) {
        Holder holder = new Holder(Page.ITEMS, category, subsection, page);
        Inventory inventory = newInventory(holder, categoryName(category) + " - " + subsection);
        fill(inventory);
        List<CosmeticDefinition> items = plugin.catalog().inCategory(category).stream()
            .filter(definition -> definition.subsection().equalsIgnoreCase(subsection)).toList();
        int start = page * 28;
        int end = Math.min(start + 28, items.size());
        int[] slots = contentSlots();
        for (int index = start; index < end; index++) {
            CosmeticDefinition definition = items.get(index);
            try {
                ItemStack icon = plugin.ecoItems().item(definition.ecoItemId());
                ItemMeta meta = icon.getItemMeta();
                meta.displayName(miniMessage.deserialize("<light_purple>" + definition.name()));
                boolean owned = plugin.storage().isOwned(player.getUniqueId(), definition.id());
                String equipped = plugin.storage().equipped(player.getUniqueId(), definition.slot());
                String status = owned
                    ? definition.id().equals(equipped) ? "<aqua>Equipped" : "<green>Unlocked"
                    : "<red>Locked";
                List<Component> lore = new ArrayList<>();
                lore.add(miniMessage.deserialize(status));
                lore.add(miniMessage.deserialize(owned
                    ? "<gray>Click to equip this cosmetic."
                    : "<gray>Redeem a ticket to unlock this cosmetic."));
                meta.lore(lore);
                icon.setItemMeta(meta);
                inventory.setItem(slots[index - start], icon);
            } catch (SQLException | RuntimeException exception) {
                plugin.getLogger().severe("Could not display cosmetic " + definition.id() + ": " + exception.getMessage());
            }
        }
        if (page > 0) {
            inventory.setItem(45, navigationItem(Material.ARROW, "<yellow>Previous page"));
        }
        if (end < items.size()) {
            inventory.setItem(53, navigationItem(Material.ARROW, "<yellow>Next page"));
        }
        inventory.setItem(49, navigationItem(Material.BARRIER, "<yellow>Back to categories"));
        player.openInventory(inventory);
    }

    private Inventory newInventory(Holder holder, String title) {
        String baseTitle = plugin.getConfig().getString("gui.title", "<dark_purple><bold>Sinner Cosmetics");
        String fullTitle = title.isBlank() ? baseTitle : baseTitle + " <dark_gray>- <light_purple>" + title;
        Inventory inventory = Bukkit.createInventory(holder, 54, miniMessage.deserialize(fullTitle));
        holder.inventory = inventory;
        return inventory;
    }

    private void fill(Inventory inventory) {
        Material accent = material(plugin.getConfig().getString("gui.accent"), Material.PURPLE_STAINED_GLASS_PANE);
        Material filler = material(plugin.getConfig().getString("gui.filler"), Material.BLACK_STAINED_GLASS_PANE);
        ItemStack dark = pane(filler);
        ItemStack purple = pane(accent);
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            boolean edge = slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8;
            inventory.setItem(slot, edge ? purple.clone() : dark.clone());
        }
    }

    private ItemStack categoryIcon(CosmeticDefinition.Category category) {
        CosmeticDefinition first = plugin.catalog().inCategory(category).stream().findFirst().orElse(null);
        if (first != null) {
            try {
                return plugin.ecoItems().item(first.ecoItemId());
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Using a built-in icon because EcoItems item " + first.ecoItemId() + " could not be loaded.");
            }
        }
        Material fallback = switch (category) {
            case ARMOR -> Material.DIAMOND_CHESTPLATE;
            case TOOLS -> Material.DIAMOND_PICKAXE;
            case WINGS -> Material.PHANTOM_MEMBRANE;
            case FUTURE_ITEMS -> Material.ENDER_CHEST;
        };
        return new ItemStack(fallback);
    }

    private ItemStack subsectionIcon(CosmeticDefinition.Category category, String subsection) {
        CosmeticDefinition first = plugin.catalog().inCategory(category).stream()
            .filter(item -> item.subsection().equalsIgnoreCase(subsection)).findFirst().orElse(null);
        if (first != null) {
            try {
                return plugin.ecoItems().item(first.ecoItemId());
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Using a built-in icon for subsection " + subsection + ".");
            }
        }
        Material fallback = category == CosmeticDefinition.Category.WINGS
            ? Material.PHANTOM_MEMBRANE
            : category == CosmeticDefinition.Category.ARMOR ? Material.IRON_CHESTPLATE
            : category == CosmeticDefinition.Category.TOOLS ? Material.IRON_PICKAXE : Material.CHEST;
        return new ItemStack(fallback);
    }

    private ItemStack navigationItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        decorateButton(item, name, List.of());
        return item;
    }

    private void decorateButton(ItemStack item, String name, List<String> loreText) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(miniMessage.deserialize(name));
        meta.lore(loreText.stream().map(miniMessage::deserialize).toList());
        item.setItemMeta(meta);
    }

    private ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private static int[] contentSlots() {
        int[] slots = new int[28];
        int index = 0;
        for (int slot = 10; slot <= 43; slot++) {
            if (slot % 9 == 0 || slot % 9 == 8) {
                continue;
            }
            slots[index++] = slot;
        }
        return slots;
    }

    private static Material material(String value, Material fallback) {
        Material found = value == null ? null : Material.matchMaterial(value.toUpperCase(Locale.ROOT));
        return found == null ? fallback : found;
    }

    private static String categoryName(CosmeticDefinition.Category category) {
        return switch (category) {
            case ARMOR -> "Armor";
            case TOOLS -> "Tools";
            case WINGS -> "Wings";
            case FUTURE_ITEMS -> "Future Items";
        };
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0
            || event.getRawSlot() >= event.getView().getTopInventory().getSize()) {
            return;
        }
        try {
            if (holder.page == Page.MAIN) {
                for (int index = 0; index < CATEGORY_SLOTS.length; index++) {
                    if (event.getRawSlot() == CATEGORY_SLOTS[index]) {
                        openSubsections(player, CosmeticDefinition.Category.values()[index]);
                        return;
                    }
                }
            } else if (holder.page == Page.SUBSECTIONS) {
                if (event.getRawSlot() == 49) {
                    open(player);
                    return;
                }
                List<String> subsections = plugin.catalog().subsections(holder.category);
                for (int index = 0; index < Math.min(subsections.size(), SUBSECTION_SLOTS.length); index++) {
                    if (event.getRawSlot() == SUBSECTION_SLOTS[index]) {
                        openItems(player, holder.category, subsections.get(index), 0);
                        return;
                    }
                }
            } else if (holder.page == Page.ITEMS) {
                if (event.getRawSlot() == 49) {
                    openSubsections(player, holder.category);
                    return;
                }
                if (event.getRawSlot() == 45 && holder.pageNumber > 0) {
                    openItems(player, holder.category, holder.subsection, holder.pageNumber - 1);
                    return;
                }
                if (event.getRawSlot() == 53) {
                    openItems(player, holder.category, holder.subsection, holder.pageNumber + 1);
                    return;
                }
                int contentIndex = indexOf(contentSlots(), event.getRawSlot());
                if (contentIndex < 0) {
                    return;
                }
                List<CosmeticDefinition> items = plugin.catalog().inCategory(holder.category).stream()
                    .filter(definition -> definition.subsection().equalsIgnoreCase(holder.subsection)).toList();
                int itemIndex = holder.pageNumber * 28 + contentIndex;
                if (itemIndex >= items.size()) {
                    return;
                }
                CosmeticDefinition definition = items.get(itemIndex);
                if (!plugin.storage().isOwned(player.getUniqueId(), definition.id())) {
                    player.sendMessage(Component.text("This cosmetic is locked. Obtain and redeem its ticket."));
                    return;
                }
                if (plugin.equipment().equip(player, definition)) {
                    player.sendMessage(Component.text(definition.name() + " equipped."));
                } else {
                    player.sendMessage(Component.text("Equip the matching armor or tool first."));
                }
            }
        } catch (SQLException | IOException | RuntimeException exception) {
            plugin.getLogger().severe("Cosmetics GUI action failed: " + exception.getMessage());
            player.sendMessage(Component.text("That cosmetics action failed. Check the server log."));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    private static int indexOf(int[] values, int sought) {
        for (int index = 0; index < values.length; index++) {
            if (values[index] == sought) {
                return index;
            }
        }
        return -1;
    }

    NamespacedKey ticketKey() {
        return ticketKey;
    }
}
