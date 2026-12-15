package dev.sinnercosmetics;

import org.bukkit.entity.Player;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
    private final NamespacedKey wearableMarkerKey;
    private final Map<CosmeticDefinition.Slot, NamespacedKey> wearableBackupKeys =
        new EnumMap<>(CosmeticDefinition.Slot.class);

    CosmeticEquipment(SinnerCosmeticsPlugin plugin, CosmeticAppearance appearance, WingManager wings) {
        this.plugin = plugin;
        this.appearance = appearance;
        this.wings = wings;
        wearableMarkerKey = new NamespacedKey(plugin, "wearable-cosmetic");
        for (CosmeticDefinition.Slot slot : armorSlots()) {
            wearableBackupKeys.put(slot, new NamespacedKey(plugin,
                "wearable-original-" + slot.name().toLowerCase(Locale.ROOT)));
        }
    }

    boolean equip(Player player, CosmeticDefinition definition) throws SQLException, IOException {
        if (!plugin.storage().isOwned(player.getUniqueId(), definition.id())) {
            return false;
        }
        ItemStack model = plugin.ecoItems().item(definition.ecoItemId());
        if (definition.slot() == CosmeticDefinition.Slot.WINGS) {
            if (useWingsAsArmor()) {
                if (definition.equipmentMode() == CosmeticDefinition.EquipmentMode.WEARABLE) {
                    plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
                    wings.unequip(player);
                    applySaved(player);
                    return true;
                }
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
                applySaved(player);
                return true;
            }
            plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
            wings.equip(player, model);
            return true;
        }
        if (definition.equipmentMode() == CosmeticDefinition.EquipmentMode.WEARABLE) {
            plugin.storage().equip(player.getUniqueId(), definition.slot(), definition.id());
            applySaved(player);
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
        restoreWearables(player);
        for (CosmeticDefinition.Slot slot : ITEM_SLOTS) {
            try {
                String id = plugin.storage().equipped(player.getUniqueId(), slot);
                CosmeticDefinition definition = id == null ? null : plugin.catalog().get(id);
                if (definition != null
                    && definition.equipmentMode() == CosmeticDefinition.EquipmentMode.WEARABLE
                    && isArmorSlot(slot)) {
                    equipWearable(player, slot, definition, plugin.ecoItems().item(definition.ecoItemId()));
                    continue;
                }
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
                    if (definition.equipmentMode() == CosmeticDefinition.EquipmentMode.WEARABLE) {
                        equipWearable(player, CosmeticDefinition.Slot.CHEST, definition, model);
                        return;
                    }
                    restoreWearable(player, CosmeticDefinition.Slot.CHEST);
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

    void restoreWearables(Player player) {
        for (CosmeticDefinition.Slot slot : armorSlots()) {
            restoreWearable(player, slot);
        }
    }

    private void equipWearable(
        Player player,
        CosmeticDefinition.Slot slot,
        CosmeticDefinition definition,
        ItemStack model
    ) throws IOException {
        NamespacedKey backupKey = wearableBackupKeys.get(slot);
        var playerData = player.getPersistentDataContainer();
        byte[] original = playerData.get(backupKey, PersistentDataType.BYTE_ARRAY);
        ItemStack current = get(player, slot);
        if (original == null) {
            ItemStack itemToRestore = current == null || current.getType().isAir()
                    ? null
                    : current;
                original = serializeItem(itemToRestore);
            playerData.set(backupKey, PersistentDataType.BYTE_ARRAY, original);
        } else if (current != null && !current.getType().isAir()
            && !isWearableForSlot(current, slot)) {
                byte[] replacement = serializeItem(current);
            if (!Arrays.equals(replacement, original)) {
                    returnToInventory(player, deserializeItem(original));
                original = replacement;
                playerData.set(backupKey, PersistentDataType.BYTE_ARRAY, original);
            }
        }

        ItemStack wearable = model.clone();
            wearable.setAmount(1);
        ItemMeta meta = wearable.getItemMeta();
        meta.getPersistentDataContainer().set(wearableMarkerKey, PersistentDataType.STRING,
            wearableMarker(slot, definition.id()));
        wearable.setItemMeta(meta);
        set(player, slot, wearable);
    }

    private void restoreWearable(Player player, CosmeticDefinition.Slot slot) {
        NamespacedKey backupKey = wearableBackupKeys.get(slot);
        var playerData = player.getPersistentDataContainer();
        byte[] original = playerData.get(backupKey, PersistentDataType.BYTE_ARRAY);
        ItemStack current = get(player, slot);
        if (original == null) {
            removeWearableCopies(player, slot);
            if (isWearableForSlot(current, slot)) {
                set(player, slot, new ItemStack(Material.AIR));
            }
            return;
        }

        try {
            ItemStack itemToRestore = deserializeItem(original);
            if (current != null && !current.getType().isAir()
                && !isWearableForSlot(current, slot)
                && !Arrays.equals(serializeItem(current), original)) {
                returnToInventory(player, current);
            }
            removeWearableCopies(player, slot);
            set(player, slot, itemToRestore);
            playerData.remove(backupKey);
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().severe("Could not restore the original " + slot + " item for "
                + player.getUniqueId() + ": " + exception.getMessage());
        }
    }

    private void removeWearableCopies(Player player, CosmeticDefinition.Slot slot) {
        var inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        for (int index = 0; index < contents.length; index++) {
            if (isWearableForSlot(contents[index], slot)) {
                contents[index] = null;
            }
        }
        inventory.setStorageContents(contents);
        if (isWearableForSlot(inventory.getItemInOffHand(), slot)) {
            inventory.setItemInOffHand(new ItemStack(Material.AIR));
        }
        for (CosmeticDefinition.Slot armorSlot : armorSlots()) {
            if (armorSlot != slot && isWearableForSlot(get(player, armorSlot), slot)) {
                set(player, armorSlot, new ItemStack(Material.AIR));
            }
        }
    }

    private static void returnToInventory(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        player.getInventory().addItem(item).values()
            .forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
    }

    private static byte[] serializeItem(ItemStack item) {
        return item == null || item.getType().isAir() ? new byte[0] : item.serializeAsBytes();
    }

    private static ItemStack deserializeItem(byte[] serialized) {
        return serialized.length == 0 ? new ItemStack(Material.AIR) : ItemStack.deserializeBytes(serialized);
    }

    private String wearableMarker(CosmeticDefinition.Slot slot, String cosmeticId) {
        return slot.name() + ":" + cosmeticId;
    }

    private String wearableMarker(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer()
            .get(wearableMarkerKey, PersistentDataType.STRING);
    }

    private boolean isWearableForSlot(ItemStack item, CosmeticDefinition.Slot slot) {
        String marker = wearableMarker(item);
        return marker != null && marker.startsWith(slot.name() + ":");
    }

    private static boolean isArmorSlot(CosmeticDefinition.Slot slot) {
        return slot == CosmeticDefinition.Slot.HEAD || slot == CosmeticDefinition.Slot.CHEST
            || slot == CosmeticDefinition.Slot.LEGS || slot == CosmeticDefinition.Slot.FEET;
    }

    private static List<CosmeticDefinition.Slot> armorSlots() {
        return List.of(
            CosmeticDefinition.Slot.HEAD,
            CosmeticDefinition.Slot.CHEST,
            CosmeticDefinition.Slot.LEGS,
            CosmeticDefinition.Slot.FEET
        );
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
