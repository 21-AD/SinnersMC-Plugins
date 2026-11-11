package dev.sinnerchat.integration;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.api.SinnerChatHook;
import dev.sinnerchat.profile.ChatProfileStore;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class PlaceholderApiHook implements SinnerChatHook {
    private final SinnerChatPlugin plugin;
    private SinnerChatExpansion expansion;

    public PlaceholderApiHook(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "placeholderapi";
    }

    @Override
    public void onEnable(SinnerChatPlugin plugin) {
        expansion = new SinnerChatExpansion();
        expansion.register();
    }

    @Override
    public String resolvePlaceholders(Player player, String text) {
        return PlaceholderAPI.setPlaceholders(player, text);
    }

    @Override
    public void onDisable() {
        if (expansion != null) {
            expansion.unregister();
        }
    }

    private final class SinnerChatExpansion extends PlaceholderExpansion {
        @Override
        public String getIdentifier() {
            return "sinnerchat";
        }

        @Override
        public String getAuthor() {
            return "21-AD";
        }

        @Override
        public String getVersion() {
            return plugin.getPluginMeta().getVersion();
        }

        @Override
        public boolean persist() {
            return true;
        }

        @Override
        public String onRequest(OfflinePlayer player, String params) {
            if (player == null) {
                return "";
            }
            ChatProfileStore.ChatProfile profile = plugin.profiles().get(player.getUniqueId());
            return switch (params.toLowerCase()) {
                case "prefix" -> profile.prefix();
                case "suffix" -> profile.suffix();
                default -> null;
            };
        }
    }
}