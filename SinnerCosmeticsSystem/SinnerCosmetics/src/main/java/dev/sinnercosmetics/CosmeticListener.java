package dev.sinnercosmetics;

import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;

import java.sql.SQLException;

final class CosmeticListener implements Listener {
    private final SinnerCosmeticsPlugin plugin;

    CosmeticListener(SinnerCosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onTicketUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
            || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()
            || !item.getItemMeta().getPersistentDataContainer().has(plugin.getTicketKey(), org.bukkit.persistence.PersistentDataType.STRING)) {
            return;
        }
        event.setCancelled(true);
        try {
            plugin.redeem(event.getPlayer(), item);
        } catch (SQLException exception) {
            plugin.getLogger().severe("Ticket redemption failed for " + event.getPlayer().getUniqueId()
                + ": " + exception.getMessage());
            event.getPlayer().sendMessage(Component.text("Ticket redemption failed. Keep the ticket and ask staff to inspect its anti-dupe status before retrying."));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.equipment().applySaved(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.equipment().applySaved(event.getPlayer());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeldItemChange(PlayerItemHeldEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.equipment().applySaved(event.getPlayer());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorChange(PlayerArmorChangeEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.equipment().applySaved(event.getPlayer());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHandSwap(PlayerSwapHandItemsEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.equipment().applySaved(event.getPlayer());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemBreak(PlayerItemBreakEvent event) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                plugin.equipment().applySaved(event.getPlayer());
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.wingsManager().removeVisual(event.getPlayer());
    }
}
