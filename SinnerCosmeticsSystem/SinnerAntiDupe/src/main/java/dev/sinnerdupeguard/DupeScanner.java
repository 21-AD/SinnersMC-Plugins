package dev.sinnerdupeguard;

import dev.sinnerdupeguard.api.DupeGuardService;
import dev.sinnerdupeguard.api.TokenInfo;
import dev.sinnerdupeguard.api.TokenStatus;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;

final class DupeScanner extends BukkitRunnable {
    private final DupeGuardPlugin plugin;
    private final DupeStorage storage;

    DupeScanner(DupeGuardPlugin plugin, DupeStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    @Override
    public void run() {
        Map<String, Integer> copies = new HashMap<>();
        Map<String, String> locations = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            collect(player.getInventory().getStorageContents(), "inventory:" + player.getName(), copies, locations);
            collect(player.getInventory().getArmorContents(), "armor:" + player.getName(), copies, locations);
            collect(player.getInventory().getExtraContents(), "extra:" + player.getName(), copies, locations);
            collect(player.getEnderChest().getContents(), "enderchest:" + player.getName(), copies, locations);
        }
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                for (BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof Chest chest
                            ? chest.getBlockInventory() : holder.getInventory();
                        collect(inventory.getContents(), state.getType().name() + ":" + state.getLocation(), copies, locations);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                collect(new ItemStack[]{item.getItemStack()}, "dropped:" + item.getLocation(), copies, locations);
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                collect(new ItemStack[]{frame.getItem()}, "item-frame:" + frame.getLocation(), copies, locations);
            }
        }
        if (copies.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            for (Map.Entry<String, Integer> entry : copies.entrySet()) {
                try {
                    TokenInfo token = storage.token(entry.getKey());
                    if (token != null && token.status() == TokenStatus.REVOKED) {
                        Bukkit.getScheduler().runTask(plugin, () -> purgeVisible(entry.getKey()));
                        continue;
                    }
                    DupeStorage.Case found = storage.observe(entry.getKey(), entry.getValue(), locations.get(entry.getKey()));
                    if (found != null) {
                        plugin.getLogger().warning("Duplicate item token " + found.tokenId() + " observed "
                            + found.copies() + " times (" + found.itemType() + "): " + found.details());
                        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcast(
                            net.kyori.adventure.text.Component.text("A duplicate item case requires review. Token: "
                                + found.tokenId()), "sinnerdupeguard.admin"));
                    }
                } catch (java.sql.SQLException | RuntimeException exception) {
                    plugin.getLogger().severe("Could not record duplicate scan for token " + entry.getKey()
                        + ": " + exception.getMessage());
                }
            }
        });
    }

    void purgeVisible(String token) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            purgePlayer(player, token);
            purge(player.getEnderChest(), token);
        }
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                for (BlockState state : chunk.getTileEntities()) {
                    if (state instanceof InventoryHolder holder) {
                        Inventory inventory = state instanceof Chest chest
                            ? chest.getBlockInventory() : holder.getInventory();
                        purge(inventory, token);
                    }
                }
            }
            for (Item item : world.getEntitiesByClass(Item.class)) {
                if (token.equals(plugin.tokenId(item.getItemStack()))) {
                    item.remove();
                }
            }
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                if (token.equals(plugin.tokenId(frame.getItem()))) {
                    frame.setItem(null);
                }
            }
        }
    }

    private void purge(Inventory inventory, String token) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (token.equals(plugin.tokenId(item))) {
                inventory.setItem(slot, null);
            }
        }
    }

    private void purgePlayer(Player player, String token) {
        var inventory = player.getInventory();
        ItemStack[] storage = inventory.getStorageContents();
        ItemStack[] armor = inventory.getArmorContents();
        ItemStack[] extra = inventory.getExtraContents();
        purge(storage, token);
        purge(armor, token);
        purge(extra, token);
        inventory.setStorageContents(storage);
        inventory.setArmorContents(armor);
        inventory.setExtraContents(extra);
    }

    private void purge(ItemStack[] items, String token) {
        for (int slot = 0; slot < items.length; slot++) {
            if (token.equals(plugin.tokenId(items[slot]))) {
                items[slot] = null;
            }
        }
    }

    private void collect(ItemStack[] items, String location, Map<String, Integer> copies, Map<String, String> locations) {
        DupeGuardService service = plugin;
        for (ItemStack item : items) {
            String id = service.tokenId(item);
            if (id == null) {
                continue;
            }
            copies.merge(id, item.getAmount(), Integer::sum);
            locations.merge(id, location, (previous, next) -> previous + ", " + next);
        }
    }
}
