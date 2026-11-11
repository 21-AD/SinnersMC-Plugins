package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class DefaultChatListener implements Listener {
    private final SinnerChatPlugin plugin;

    public DefaultChatListener(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onAsyncChat(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("chat.force-default", true)) {
            return;
        }

        event.setCancelled(true);
        String rawMessage = PlainTextComponentSerializer.plainText().serialize(event.message());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!event.getPlayer().isOnline()) {
                return;
            }
            boolean allowFormatting = plugin.getConfig().getBoolean("chat.allow-player-formatting", true);
            Component message = plugin.formatter().format(event.getPlayer(), rawMessage, allowFormatting);
            plugin.broadcast(event.getPlayer(), rawMessage, message);
        });
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.sendResourcePack(event.getPlayer());
    }
}