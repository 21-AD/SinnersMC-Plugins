package dev.sinnercosmetics;

import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

final class CosmeticAppearance {
    private final NamespacedKey snapshotKey;
    private final NamespacedKey overlayKey;

    CosmeticAppearance(SinnerCosmeticsPlugin plugin) {
        snapshotKey = new NamespacedKey(plugin, "appearance-original");
        overlayKey = new NamespacedKey(plugin, "appearance-overlay");
    }

    boolean apply(ItemStack target, ItemStack model) throws IOException {
        if (target == null || target.getType().isAir() || model == null || model.getType().isAir()) {
            return false;
        }
        ItemMeta targetMeta = target.getItemMeta();
        ItemMeta modelMeta = model.getItemMeta();
        if (modelMeta == null || (!modelMeta.hasItemModel() && !modelMeta.hasCustomModelDataComponent())) {
            throw new IllegalArgumentException("The selected EcoItems item has no model or custom model data");
        }
        PersistentDataContainer data = targetMeta.getPersistentDataContainer();
        if (data.has(snapshotKey, PersistentDataType.STRING)) {
            restoreMeta(targetMeta, data);
        }
        data.set(snapshotKey, PersistentDataType.STRING, encode(targetMeta));
        if (modelMeta.hasItemModel()) {
            targetMeta.setItemModel(modelMeta.getItemModel());
        } else {
            targetMeta.setItemModel(null);
        }
        CustomModelDataComponent source = modelMeta.getCustomModelDataComponent();
        if (modelMeta.hasCustomModelDataComponent()) {
            CustomModelDataComponent destination = targetMeta.getCustomModelDataComponent();
            destination.setFloats(source.getFloats());
            destination.setFlags(source.getFlags());
            destination.setStrings(source.getStrings());
            destination.setColors(source.getColors());
            targetMeta.setCustomModelDataComponent(destination);
        } else {
            clearCustomModelData(targetMeta);
        }
        data.set(overlayKey, PersistentDataType.STRING, "1");
        target.setItemMeta(targetMeta);
        return true;
    }

    boolean restore(ItemStack item) throws IOException {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        String encoded = data.get(snapshotKey, PersistentDataType.STRING);
        if (encoded == null) {
            return false;
        }
        restoreMeta(meta, data);
        data.remove(snapshotKey);
        data.remove(overlayKey);
        item.setItemMeta(meta);
        return true;
    }

    boolean hasOverlay(ItemStack item) {
        return item != null && item.hasItemMeta()
            && item.getItemMeta().getPersistentDataContainer().has(overlayKey, PersistentDataType.STRING);
    }

    private String encode(ItemMeta meta) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("has-item-model", meta.hasItemModel());
        yaml.set("item-model", meta.hasItemModel() ? meta.getItemModel().toString() : "");
        yaml.set("has-custom-data", meta.hasCustomModelDataComponent());
        CustomModelDataComponent component = meta.getCustomModelDataComponent();
        yaml.set("floats", component.getFloats());
        yaml.set("flags", component.getFlags());
        yaml.set("strings", component.getStrings());
        yaml.set("colors", component.getColors().stream().map(Color::asRGB).toList());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(yaml.saveToString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private void restoreMeta(ItemMeta meta, PersistentDataContainer data) throws IOException {
        String encoded = data.get(snapshotKey, PersistentDataType.STRING);
        if (encoded == null) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(new String(Base64.getDecoder().decode(encoded), java.nio.charset.StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | InvalidConfigurationException exception) {
            throw new IOException("Cosmetic appearance snapshot is invalid", exception);
        }
        if (yaml.getBoolean("has-item-model")) {
            NamespacedKey model = NamespacedKey.fromString(yaml.getString("item-model", ""));
            if (model == null) {
                throw new IOException("Saved item model key is invalid");
            }
            meta.setItemModel(model);
        } else {
            meta.setItemModel(null);
        }
        if (yaml.getBoolean("has-custom-data")) {
            CustomModelDataComponent component = meta.getCustomModelDataComponent();
            component.setFloats(yaml.getFloatList("floats"));
            component.setFlags(yaml.getBooleanList("flags"));
            component.setStrings(yaml.getStringList("strings"));
            component.setColors(yaml.getIntegerList("colors").stream().map(Color::fromRGB).toList());
            meta.setCustomModelDataComponent(component);
        } else {
            clearCustomModelData(meta);
        }
    }

    private static void clearCustomModelData(ItemMeta meta) {
        CustomModelDataComponent component = meta.getCustomModelDataComponent();
        component.setFloats(java.util.List.of());
        component.setFlags(java.util.List.of());
        component.setStrings(java.util.List.of());
        component.setColors(java.util.List.of());
        meta.setCustomModelDataComponent(component);
    }
}
