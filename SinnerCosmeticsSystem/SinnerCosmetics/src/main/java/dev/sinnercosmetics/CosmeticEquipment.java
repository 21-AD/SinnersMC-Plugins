package dev.sinnercosmetics;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

final class CosmeticEquipment {
    private static final List<CosmeticDefinition.Slot> ITEM_SLOTS = List.of(
        CosmeticDefinition.Slot.HEAD,
        CosmeticDefinition.Slot.CHEST,
        CosmeticDefinition.Slot.LEGS,
        CosmeticDefinition.Slot.FEET,
        CosmeticDefinition.Slot.HAND,
        CosmeticDefinition.Slot.OFF_HAND
    );

    private final SinnerCosmeticsPlugin plugin;
    private final CosmeticAppearance appearance;
    private final WingManager wings;

    CosmeticEquipment(SinnerCosmeticsPlugin plugin, CosmeticAppearance appearance, WingManager wings) {
        this.plugin = plugin;
        this.appearance = appearance;
        this.wings = wings;
    }

    boolean equip(Player player, CosmeticDefinition definition) throws SQLException, IOException {
        if (!plugin.storage().isOwned(player.getUniqueId(), definition.id())) {
            return false;
        }
        ItemStack model = plugin.ecoItems().item(definition.ecoItemId());
        if (definition.slot() == CosmeticDefinition.Slot.WINGS) {
            if (useWingsAsArmor()) {
                ItemStack chestplate = player.getInventory().getChestplate();
                if (chestplate == null || chestplate.getType().isAir()) {
                    return false;
                }
                ItemStack changed = chestplate.clone();
                if (!appearance.apply(changed, model)) {
                    return false;
                }
                plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
                wings.unequip(player);
                wings.equipFlight(player);
                player.getInventory().setChestplate(changed);
                return true;
            }
            plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
            wings.equip(player, model);
            return true;
        }
        ItemStack target = get(player, definition.slot());
        if (target == null || target.getType().isAir()) {
            return false;
        }
        ItemStack changed = target.clone();
        if (!appearance.apply(changed, model)) {
            return false;
        }
        plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
        if (definition.slot() == CosmeticDefinition.Slot.CHEST && useWingsAsArmor()) {
            applySaved(player);
            return true;
        }
        set(player, definition.slot(), changed);
        return true;
    }

    boolean unequip(Player player, CosmeticDefinition.Slot slot) throws SQLException, IOException {
        if (slot == CosmeticDefinition.Slot.WINGS) {
            plugin.storage().clearEquipped(player.getUniqueId(), slot);
            wings.unequip(player);
            restoreAll(player);
            applySaved(player);
            return true;
        }
        plugin.storage().clearEquipped(player.getUniqueId(), slot);
        restoreAll(player);
        applySaved(player);
        return true;
    }

    void applySaved(Player player) {
        restoreAll(player);
        for (CosmeticDefinition.Slot slot : ITEM_SLOTS) {
            try {
                String id = plugin.storage().equipped(player.getUniqueId(), slot);
                CosmeticDefinition definition = id == null ? null : plugin.catalog().get(id);
                ItemStack current = get(player, slot);
                if (definition != null && current != null && !current.getType().isAir()) {
                    ItemStack changed = current.clone();
                    if (appearance.apply(changed, plugin.ecoItems().item(definition.ecoItemId()))) {
                        set(player, slot, changed);
                    }
                }
            } catch (SQLException | IOException | RuntimeException exception) {
                plugin.getLogger().severe("Could not apply saved cosmetic " + slot + " for "
                    + player.getUniqueId() + ": " + exception.getMessage());
            }
        }
        try {
            String id = plugin.storage().equipped(player.getUniqueId(), CosmeticDefinition.Slot.WINGS);
            CosmeticDefinition definition = id == null ? null : plugin.catalog().get(id);
            if (definition != null) {
                ItemStack model = plugin.ecoItems().item(definition.ecoItemId());
                if (useWingsAsArmor()) {
                    wings.equipFlight(player);
                    ItemStack chestplate = player.getInventory().getChestplate();
                    if (chestplate != null && !chestplate.getType().isAir()) {
                        ItemStack changed = chestplate.clone();
                        if (appearance.apply(changed, model)) {
                            player.getInventory().setChestplate(changed);
                        }
                    }
                } else {
                    wings.equip(player, model);
                }
            }
        } catch (SQLException | IOException | RuntimeException exception) {
            plugin.getLogger().severe("Could not apply saved wings for " + player.getUniqueId()
                + ": " + exception.getMessage());
        }
    }

    void restoreAll(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack current = player.getInventory().getItem(slot);
            if (appearance.hasOverlay(current)) {
                ItemStack restored = current.clone();
                try {
                    appearance.restore(restored);
                    player.getInventory().setItem(slot, restored);
                } catch (IOException exception) {
                    plugin.getLogger().severe("Could not restore a cosmetic item for " + player.getUniqueId()
                        + ": " + exception.getMessage());
                }
            }
        }
        for (int slot = 0; slot < player.getInventory().getArmorContents().length; slot++) {
            ItemStack current = player.getInventory().getArmorContents()[slot];
            if (appearance.hasOverlay(current)) {
                ItemStack restored = current.clone();
                try {
                    appearance.restore(restored);
                    switch (slot) {
                        case 0 -> player.getInventory().setBoots(restored);
                        case 1 -> player.getInventory().setLeggings(restored);
                        case 2 -> player.getInventory().setChestplate(restored);
                        case 3 -> player.getInventory().setHelmet(restored);
                        default -> throw new IllegalStateException("Unexpected armor slot " + slot);
                    }
                } catch (IOException exception) {
                    plugin.getLogger().severe("Could not restore an equipped cosmetic for " + player.getUniqueId()
                        + ": " + exception.getMessage());
                }
            }
        }
    }

    private static ItemStack get(Player player, CosmeticDefinition.Slot slot) {
        return switch (slot) {
            case HEAD -> player.getInventory().getHelmet();
            case CHEST -> player.getInventory().getChestplate();
            case LEGS -> player.getInventory().getLeggings();
            case FEET -> player.getInventory().getBoots();
            case HAND -> player.getInventory().getItemInMainHand();
            case OFF_HAND -> player.getInventory().getItemInOffHand();
            default -> null;
        };
    }

    private static void set(Player player, CosmeticDefinition.Slot slot, ItemStack item) {
        switch (slot) {
            case HEAD -> player.getInventory().setHelmet(item);
            case CHEST -> player.getInventory().setChestplate(item);
            case LEGS -> player.getInventory().setLeggings(item);
            case FEET -> player.getInventory().setBoots(item);
            case HAND -> player.getInventory().setItemInMainHand(item);
            case OFF_HAND -> player.getInventory().setItemInOffHand(item);
            default -> throw new IllegalArgumentException("Slot cannot hold an item overlay: " + slot);
        }
    }

    private boolean useWingsAsArmor() {
        return plugin.getConfig().getBoolean("wing-display.equip-as-armor", false);
    }
}
