package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.animation.AnimatedGlyphService;
import dev.sinnerchat.profile.ChatProfileStore;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.Locale;

public final class SinnerChatCommand implements CommandExecutor {
    private final SinnerChatPlugin plugin;

    public SinnerChatCommand(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("chatcolor")) {
            return handleChatColor(sender, args);
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!requireAdmin(sender)) {
                return true;
            }
            plugin.reloadConfig();
            plugin.refreshBetterGuiColorMenu();
            sender.sendMessage("SinnerChat configuration reloaded.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("gif")) {
            if (!requireAdmin(sender)) {
                return true;
            }
            if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
                var names = plugin.animatedGlyphs().names();
                sender.sendMessage(names.isEmpty() ? "No GIFs have been generated yet." : "GIF glyphs: " + String.join(", ", names));
                return true;
            }
            if (args.length == 2 && (args[1].equalsIgnoreCase("generate") || args[1].equalsIgnoreCase("reload"))) {
                try {
                    AnimatedGlyphService.PackResult result = plugin.animatedGlyphs().generate();
                    plugin.refreshResourcePackForOnlinePlayers();
                    sender.sendMessage("Generated animated pack: " + result.gifCount() + " GIF(s), " + result.frameCount() + " frame glyph(s).");
                    sender.sendMessage("Archive: " + result.archive() + " | SHA-1: " + result.sha1());
                    if (plugin.getConfig().getString("resource-pack.url", "").isBlank()) {
                        sender.sendMessage("Host this ZIP over HTTPS and set resource-pack.url to distribute it to clients.");
                    }
                } catch (IOException | IllegalArgumentException exception) {
                    sender.sendMessage("GIF pack generation failed: " + exception.getMessage());
                    plugin.getLogger().warning("GIF pack generation failed: " + exception.getMessage());
                }
                return true;
            }
            sender.sendMessage("Usage: /sinnerchat gif <generate|list>");
            return true;
        }
        if (args.length < 3 || !(args[0].equalsIgnoreCase("prefix") || args[0].equalsIgnoreCase("suffix"))) {
            sendUsage(sender);
            return true;
        }
        if (!requireAdmin(sender)) {
            return true;
        }

        String field = args[0].toLowerCase(Locale.ROOT);
        String operation = args[1].toLowerCase(Locale.ROOT);
        OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[2]);
        if (target == null) {
            sender.sendMessage("Player is not online or cached: " + args[2]);
            return true;
        }

        if (operation.equals("clear")) {
            plugin.profiles().clear(target.getUniqueId(), field);
            sender.sendMessage("Cleared " + field + " for " + target.getName() + ".");
            return true;
        }
        if (!operation.equals("set") || args.length < 4) {
            sender.sendMessage("Usage: /sinnerchat " + field + " set <online-player> <MiniMessage>");
            return true;
        }

        String value = String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length));
        if (field.equals("prefix")) {
            plugin.profiles().setPrefix(target.getUniqueId(), value);
        } else {
            plugin.profiles().setSuffix(target.getUniqueId(), value);
        }
        sender.sendMessage("Updated " + field + " for " + target.getName() + ".");
        return true;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("sinnerchat.admin")) {
            return true;
        }
        sender.sendMessage("You do not have permission to manage SinnerChat.");
        return false;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage("Usage: /sinnerchat <prefix|suffix> <set|clear> <online-player> [MiniMessage]");
        sender.sendMessage("Usage: /sinnerchat gif <generate|list> | /sinnerchat reload");
    }

    private boolean handleChatColor(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            if (sender instanceof Player player && plugin.openChatColorMenu(player)) {
                return true;
            }
            if (args.length > 0) {
                sender.sendMessage("BetterGUI is not enabled; use /chatcolor list, /chatcolor buy <color>, or /chatcolor enable <color>.");
                return true;
            }
            sendColorList(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            sendColorList(sender);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This chat color command requires a player.");
            return true;
        }

        String operation = args[0].toLowerCase(Locale.ROOT);
        if (operation.equals("current")) {
            ChatProfileStore.ChatProfile profile = plugin.profiles().get(player.getUniqueId());
            String selected = profile.chatColor().isBlank()
                ? plugin.getConfig().getString("chat.default-color", "white")
                : profile.chatColor();
            sender.sendMessage("Current chat color: " + displayName(selected));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("Usage: /chatcolor [gui|list|current|buy|enable] [color]");
            return true;
        }

        String colorId = args[1].toLowerCase(Locale.ROOT);
        if (!isConfiguredColor(colorId)) {
            sender.sendMessage("Unknown chat color: " + colorId);
            return true;
        }
        ChatProfileStore.ChatProfile profile = plugin.profiles().get(player.getUniqueId());
        String defaultColor = plugin.getConfig().getString("chat.default-color", "white");
        boolean unlocked = colorId.equalsIgnoreCase(defaultColor) || profile.unlockedChatColors().contains(colorId);

        if (operation.equals("enable") || operation.equals("set")) {
            if (!unlocked) {
                sender.sendMessage("You haven't unlocked that color. Use /chatcolor buy " + colorId + ".");
                return true;
            }
            plugin.profiles().setChatColor(player.getUniqueId(), colorId);
            sender.sendMessage("Enabled chat color: " + displayName(colorId));
            return true;
        }
        if (!operation.equals("buy")) {
            sender.sendMessage("Usage: /chatcolor [gui|list|current|buy|enable] [color]");
            return true;
        }
        if (unlocked) {
            sender.sendMessage("You already own that chat color. Use /chatcolor enable " + colorId + ".");
            return true;
        }

        double cost = plugin.getConfig().getDouble("chat-colors." + colorId + ".cost-credits", 0.0D);
        if (!Double.isFinite(cost) || cost < 0.0D) {
            sender.sendMessage("That color has an invalid configured price. Contact staff.");
            return true;
        }
        if (cost > 0.0D) {
            Economy economy = plugin.creditsEconomy();
            if (economy == null) {
                sender.sendMessage("Credit purchases are unavailable because the SinnerCred Credits economy is not hooked.");
                return true;
            }
            EconomyResponse response = economy.withdrawPlayer(player, cost);
            if (!response.transactionSuccess()) {
                sender.sendMessage("You need " + plugin.formatCredits(cost) + " Credits to buy that color.");
                return true;
            }
        }

        plugin.profiles().unlockChatColor(player.getUniqueId(), colorId);
        sender.sendMessage("Purchased " + displayName(colorId) + " chat color for " + plugin.formatCredits(cost) + " Credits. Use /chatcolor enable " + colorId + ".");
        return true;
    }

    private void sendColorList(CommandSender sender) {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        if (colors == null) {
            sender.sendMessage("No chat colors are configured.");
            return;
        }
        Player player = sender instanceof Player online ? online : null;
        ChatProfileStore.ChatProfile profile = player == null ? null : plugin.profiles().get(player.getUniqueId());
        String selected = profile == null ? "" : profile.chatColor();
        if (selected.isBlank()) {
            selected = plugin.getConfig().getString("chat.default-color", "white");
        }
        sender.sendMessage("Available chat colors:");
        for (String id : colors.getKeys(false)) {
            double cost = colors.getDouble(id + ".cost-credits", 0.0D);
            boolean unlocked = id.equalsIgnoreCase(plugin.getConfig().getString("chat.default-color", "white"))
                || profile != null && profile.unlockedChatColors().contains(id);
            String state = id.equalsIgnoreCase(selected) ? " [selected]" : unlocked ? " [owned]" : " [buy: " + plugin.formatCredits(cost) + " Credits]";
            sender.sendMessage("- " + displayName(id) + state);
        }
    }

    private boolean isConfiguredColor(String colorId) {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        return colors != null && colors.isConfigurationSection(colorId);
    }

    private String displayName(String colorId) {
        return plugin.getConfig().getString("chat-colors." + colorId + ".display-name", colorId);
    }
}