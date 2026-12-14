package dev.sinnercosmetics;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

final class EcoItemsHook {
    private final SinnerCosmeticsPlugin plugin;
    private Plugin ecoItems;

    EcoItemsHook(SinnerCosmeticsPlugin plugin) {
        this.plugin = plugin;
        refresh();
    }

    boolean isAvailable() {
        return ecoItems != null && ecoItems.isEnabled();
    }

    void refresh() {
        Plugin found = Bukkit.getPluginManager().getPlugin("EcoItems");
        ecoItems = found != null && found.isEnabled() ? found : null;
    }

    ItemStack item(String id) {
        if (!isAvailable()) {
            throw new IllegalStateException("EcoItems is not enabled; cosmetic item lookup is unavailable");
        }
        try {
            ClassLoader loader = ecoItems.getClass().getClassLoader();
            Class<?> ecoItemsClass = Class.forName("com.willfp.ecoitems.items.EcoItems", true, loader);
            Field singleton = ecoItemsClass.getField("INSTANCE");
            Object api = singleton.get(null);
            Method lookup = ecoItemsClass.getMethod("getByID", String.class);
            Object ecoItem = lookup.invoke(api, id);
            if (ecoItem == null) {
                throw new IllegalArgumentException("EcoItems has no item with ID " + id);
            }
            Method getItemStack = ecoItem.getClass().getMethod("getItemStack");
            Object stack = getItemStack.invoke(ecoItem);
            if (!(stack instanceof ItemStack item) || item.getType().isAir()) {
                throw new IllegalStateException("EcoItems returned an invalid item for " + id);
            }
            return item.clone();
        } catch (ClassNotFoundException | NoSuchFieldException | NoSuchMethodException
                 | IllegalAccessException | InvocationTargetException exception) {
            plugin.getLogger().severe("EcoItems lookup failed for " + id + ": " + exception.getMessage());
            throw new IllegalStateException("Could not load EcoItems item " + id, exception);
        }
    }
}
