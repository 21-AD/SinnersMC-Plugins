package dev.sinnercred.proxy;

import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.ProxyServer;

import java.util.Locale;
import java.util.Optional;

final class SinnerCredProxyCommand extends Command {
    private final SinnerCredProxyPlugin plugin;
    private final ProxyDatabase database;
    private final ProxySettings settings;

    SinnerCredProxyCommand(SinnerCredProxyPlugin plugin, ProxyDatabase database, ProxySettings settings) {
        super(settings.commandLabel(), null, settings.commandAlias());
        this.plugin = plugin;
        this.database = database;
        this.settings = settings;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "balance" -> balance(sender, args);
            case "pay" -> pay(sender, args);
            case "admin" -> admin(sender, args);
            default -> sendHelp(sender);
        }
    }

    private void balance(CommandSender sender, String[] args) {
        if (args.length > 2) {
            sender.sendMessage(new TextComponent("Usage: /" + settings.commandLabel() + " balance [online-player]"));
            return;
        }
        ProxiedPlayer target;
        if (args.length == 1) {
            if (!(sender instanceof ProxiedPlayer player)) {
                sender.sendMessage(new TextComponent("Console usage: /" + settings.commandLabel() + " balance <online-player>"));
                return;
            }
            target = player;
        } else {
            if (!sender.hasPermission("sinnercred.admin")) {
                sender.sendMessage(new TextComponent("You do not have permission to view another player's balance."));
                return;
            }
            target = findOnline(args[1]).orElse(null);
            if (target == null) {
                sender.sendMessage(new TextComponent("That player is not online on this proxy."));
                return;
            }
        }
        ProxiedPlayer balanceTarget = target;
        plugin.executeDatabaseTask(sender, "read balances", () -> database.balances(balanceTarget.getUniqueId()),
            balances -> balanceTarget.sendMessage(new TextComponent(format(balances))));
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof ProxiedPlayer player)) {
            sender.sendMessage(new TextComponent("Only players can make payments."));
            return;
        }
        if (args.length != 4) {
            sender.sendMessage(new TextComponent(
                "Usage: /" + settings.commandLabel() + " pay <credits|coins> <online-player> <amount>"));
            return;
        }
        ProxyCurrency currency;
        double amount;
        try {
            currency = ProxyCurrency.parse(args[1]);
            amount = ProxyMoney.parse(args[3], settings.decimals(), false);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(new TextComponent("Use a valid currency and positive amount with at most "
                + settings.decimals() + " decimal places."));
            return;
        }
        ProxiedPlayer target = findOnline(args[2]).orElse(null);
        if (target == null) {
            sender.sendMessage(new TextComponent("That player is not online on this proxy."));
            return;
        }
        if (target.getUniqueId().equals(player.getUniqueId())) {
            sender.sendMessage(new TextComponent("You cannot pay yourself."));
            return;
        }
        plugin.executeDatabaseTask(sender, "transfer balance", () -> database.transfer(
            player.getUniqueId(), target.getUniqueId(), currency, amount), result -> {
            if (!result.transferred()) {
                player.sendMessage(new TextComponent("You do not have enough " + currency.column() + "."));
                return;
            }
            player.sendMessage(new TextComponent("Sent " + format(amount) + " " + currency.column() + " to "
                + target.getName() + ". Your new balance: " + format(result.senderBalance()) + "."));
            target.sendMessage(new TextComponent("Received " + format(amount) + " " + currency.column() + " from "
                + player.getName() + ". Your new balance: " + format(result.recipientBalance()) + "."));
        });
    }

    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sinnercred.admin")) {
            sender.sendMessage(new TextComponent("You do not have permission to manage SinnerCred balances."));
            return;
        }
        if (args.length != 5) {
            sender.sendMessage(new TextComponent("Usage: /" + settings.commandLabel()
                + " admin <add|set|take> <credits|coins> <online-player> <amount>"));
            return;
        }
        ProxyDatabase.Mutation mutation = switch (args[1].toLowerCase(Locale.ROOT)) {
            case "add" -> ProxyDatabase.Mutation.ADD;
            case "set" -> ProxyDatabase.Mutation.SET;
            case "take" -> ProxyDatabase.Mutation.TAKE;
            default -> null;
        };
        if (mutation == null) {
            sender.sendMessage(new TextComponent("Action must be add, set, or take."));
            return;
        }
        ProxyCurrency currency;
        double amount;
        try {
            currency = ProxyCurrency.parse(args[2]);
            amount = ProxyMoney.parse(args[4], settings.decimals(), mutation == ProxyDatabase.Mutation.SET);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(new TextComponent("Use a valid currency and amount with at most "
                + settings.decimals() + " decimal places."));
            return;
        }
        ProxiedPlayer target = findOnline(args[3]).orElse(null);
        if (target == null) {
            sender.sendMessage(new TextComponent("That player is not online on this proxy."));
            return;
        }
        plugin.executeDatabaseTask(sender, "change balance", () -> database.change(
            target.getUniqueId(), currency, mutation, amount), result -> {
            if (!result.changed()) {
                sender.sendMessage(new TextComponent("The player does not have enough " + currency.column() + "."));
                return;
            }
            sender.sendMessage(new TextComponent("Updated " + target.getName() + "'s " + currency.column()
                + " balance to " + format(result.balance()) + "."));
        });
    }

    private Optional<ProxiedPlayer> findOnline(String name) {
        return ProxyServer.getInstance().getPlayers().stream()
            .filter(player -> player.getName().equalsIgnoreCase(name))
            .findFirst();
    }

    private String format(ProxyDatabase.Balances balances) {
        return "Credits: " + format(balances.credits()) + " | Coins: " + format(balances.coins());
    }

    private String format(double amount) {
        return String.format(Locale.ROOT, "%." + settings.decimals() + "f", amount);
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(new TextComponent("/" + settings.commandLabel() + " balance [online-player]"));
        sender.sendMessage(new TextComponent("/" + settings.commandLabel()
            + " pay <credits|coins> <online-player> <amount>"));
        sender.sendMessage(new TextComponent("/" + settings.commandLabel()
            + " admin <add|set|take> <credits|coins> <online-player> <amount>"));
        sender.sendMessage(new TextComponent("Token and inventory commands remain on Paper backends."));
    }
}
