package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ChatGradientCommand implements CommandExecutor, TabCompleter {
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern HEX_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}");

    private final SinnerChatPlugin plugin;

    public ChatGradientCommand(SinnerChatPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("sinnerchat.admin")) {
            sender.sendMessage("You do not have permission to manage chat gradients.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            listGradients(sender);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            removeGradient(sender, args[1].toLowerCase(Locale.ROOT));
            return true;
        }
        if (args.length < 5 || !args[0].equalsIgnoreCase("add")) {
            sendUsage(sender);
            return true;
        }

        String id = args[1].toLowerCase(Locale.ROOT);
        if (!ID_PATTERN.matcher(id).matches()) {
            sender.sendMessage("Gradient ID must use lowercase letters, numbers, underscores, or hyphens (max 32 chars).");
            return true;
        }
        if (plugin.getConfig().getConfigurationSection("chat-colors." + id) != null) {
            sender.sendMessage("A chat color already uses that ID: " + id);
            return true;
        }

        double cost;
        try {
            cost = Double.parseDouble(args[2]);
        } catch (NumberFormatException exception) {
            sender.sendMessage("Enter a valid Credits price.");
            return true;
        }
        if (!Double.isFinite(cost) || cost < 0.0D) {
            sender.sendMessage("Credits price must be finite and non-negative.");
            return true;
        }

        List<String> stops = new ArrayList<>();
        for (int index = 3; index < args.length; index++) {
            if (!HEX_PATTERN.matcher(args[index]).matches()) {
                sender.sendMessage("Invalid hex stop: " + args[index] + ". Use #RRGGBB.");
                return true;
            }
            stops.add(args[index].toUpperCase(Locale.ROOT));
        }
        if (stops.size() < 2) {
            sender.sendMessage("A gradient needs at least two hex color stops.");
            return true;
        }

        String path = "chat-colors." + id;
        plugin.getConfig().set(path + ".display-name", titleCase(id));
        plugin.getConfig().set(path + ".gradient", stops);
        plugin.getConfig().set(path + ".cost-credits", cost);
        plugin.saveConfig();
        plugin.refreshBetterGuiColorMenu();
        sender.sendMessage("Added gradient " + id + " with " + stops.size() + " color stops, price "
            + plugin.formatCredits(cost) + " Credits.");
        sender.sendMessage("Players can buy/select it with /chatcolor buy " + id + " and /chatcolor enable " + id + ".");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("sinnerchat.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return matching(List.of("add", "list", "remove"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
            if (colors == null) {
                return List.of();
            }
            List<String> gradients = colors.getKeys(false).stream()
                .filter(id -> !colors.getStringList(id + ".gradient").isEmpty())
                .toList();
            return matching(gradients, args[1]);
        }
        return List.of();
    }

    private void listGradients(CommandSender sender) {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        List<String> gradients = new ArrayList<>();
        if (colors != null) {
            for (String id : colors.getKeys(false)) {
                if (!colors.getStringList(id + ".gradient").isEmpty()) {
                    gradients.add(id);
                }
            }
        }
        sender.sendMessage(gradients.isEmpty() ? "No chat gradients are configured." : "Chat gradients: " + String.join(", ", gradients));
    }

    private void removeGradient(CommandSender sender, String id) {
        ConfigurationSection color = plugin.getConfig().getConfigurationSection("chat-colors." + id);
        if (color == null || color.getStringList("gradient").isEmpty()) {
            sender.sendMessage("No gradient found with ID: " + id);
            return;
        }
        if (id.equalsIgnoreCase(plugin.getConfig().getString("chat.default-color", "white"))) {
            sender.sendMessage("You cannot remove the configured default chat color.");
            return;
        }
        plugin.getConfig().set("chat-colors." + id, null);
        plugin.saveConfig();
        plugin.refreshBetterGuiColorMenu();
        sender.sendMessage("Removed chat gradient: " + id);
    }

    private String titleCase(String id) {
        String spaced = id.replace('_', ' ').replace('-', ' ');
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private List<String> matching(List<String> options, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
            .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(normalized))
            .toList();
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage("Usage: /chatgradient add <id> <credits> <#hex1> <#hex2> [#hex3...]");
        sender.sendMessage("Usage: /chatgradient list | /chatgradient remove <id>");
    }
}