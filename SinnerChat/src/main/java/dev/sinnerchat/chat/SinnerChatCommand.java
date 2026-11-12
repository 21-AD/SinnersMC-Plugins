package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.animation.AnimatedGlyphService;
import dev.sinnerchat.api.CurrencyPayment;
import dev.sinnerchat.profile.ChatProfileStore;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

public final class SinnerChatCommand implements CommandExecutor, TabCompleter {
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
            plugin.animatedGlyphs().validateChatColorReferences();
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 0) {
            return List.of();
        }
        if (command.getName().equalsIgnoreCase("chatcolor")) {
            return completeChatColor(args);
        }
        if (!sender.hasPermission("sinnerchat.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return matching(List.of("prefix", "suffix", "gif", "reload"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("gif")) {
            return matching(List.of("generate", "list", "reload"), args[1]);
        }
        if ((args[0].equalsIgnoreCase("prefix") || args[0].equalsIgnoreCase("suffix"))
            && args.length == 2) {
            return matching(List.of("set", "clear"), args[1]);
        }
        if ((args[0].equalsIgnoreCase("prefix") || args[0].equalsIgnoreCase("suffix"))
            && args.length == 3) {
            return matching(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[2]);
        }
        return List.of();
    }

    private List<String> completeChatColor(String[] args) {
        if (args.length == 1) {
            return matching(List.of("gui", "list", "current", "buy", "enable"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("buy") || args[0].equalsIgnoreCase("enable"))) {
            ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
            return colors == null ? List.of() : matching(new ArrayList<>(colors.getKeys(false)), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("buy")) {
            return matching(List.of("credits", "coins"), args[2]);
        }
        return List.of();
    }

    private List<String> matching(List<String> options, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
            .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(normalized))
            .toList();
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
            sender.sendMessage(plugin.formatter().deserialize("Current chat color: " + displayName(selected)));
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
            sender.sendMessage(plugin.formatter().deserialize("Enabled chat color: " + displayName(colorId)));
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

        if (args.length > 3 || args.length == 3 && !args[2].equalsIgnoreCase("credits") && !args[2].equalsIgnoreCase("coins")) {
            sender.sendMessage("Usage: /chatcolor buy <color> [credits|coins]");
            return true;
        }
        boolean coins = args.length == 3 && args[2].equalsIgnoreCase("coins");
        String pricePath = "chat-colors." + colorId + (coins ? ".cost-coins" : ".cost-credits");
        if (coins && !plugin.getConfig().isSet(pricePath)) {
            sender.sendMessage("This color does not have a Coins price configured.");
            return true;
        }
        OptionalDouble price = ColorPrice.parse(plugin.getConfig().get(pricePath), !coins);
        if (price.isEmpty()) {
            sender.sendMessage("That color has an invalid configured price. Contact staff.");
            return true;
        }
        double cost = price.getAsDouble();
        CurrencyPayment economy = null;
        String currency = coins ? "Coins" : "Credits";
        if (cost > 0.0D) {
            economy = plugin.currencyPayment(coins);
            if (economy == null) {
                sender.sendMessage(currency + " purchases are unavailable because the SinnerCred economy is not hooked.");
                return true;
            }
            CurrencyPayment.Result response = economy.withdraw(player, cost);
            if (!response.success()) {
                sender.sendMessage("Purchase failed: " + response.error());
                return true;
            }
        }

        if (!plugin.profiles().unlockChatColor(player.getUniqueId(), colorId)) {
            if (economy != null) {
                CurrencyPayment.Result refund = economy.deposit(player, cost);
                if (!refund.success()) {
                    plugin.getLogger().severe("Refund failed for " + player.getUniqueId() + ": " + cost + " " + currency + ": " + refund.error());
                    sender.sendMessage("The color could not be saved and your refund failed. Contact staff.");
                    return true;
                }
            }
            sender.sendMessage("The color could not be saved; no payment was retained.");
            return true;
        }
        sender.sendMessage(plugin.formatter().deserialize("Purchased " + displayName(colorId) + " chat color for "
            + plugin.formatCredits(cost) + " " + currency + ". Use /chatcolor enable " + colorId + "."));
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
            OptionalDouble creditPrice = ColorPrice.parse(colors.get(id + ".cost-credits"), true);
            boolean unlocked = id.equalsIgnoreCase(plugin.getConfig().getString("chat.default-color", "white"))
                || profile != null && profile.unlockedChatColors().contains(id);
            String coinPath = id + ".cost-coins";
            OptionalDouble coinPrice = ColorPrice.parse(colors.get(coinPath), false);
            String credits = creditPrice.isPresent() ? plugin.formatCredits(creditPrice.getAsDouble()) + " Credits" : "Credits unavailable";
            String coins = colors.isSet(coinPath) ? coinPrice.isPresent() ? " or " + plugin.formatCredits(coinPrice.getAsDouble()) + " Coins" : " or Coins unavailable" : "";
            String state = id.equalsIgnoreCase(selected) ? " [selected]" : unlocked ? " [owned]" : " [buy: " + credits + coins + "]";
            sender.sendMessage(plugin.formatter().deserialize("- " + displayName(id) + state));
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