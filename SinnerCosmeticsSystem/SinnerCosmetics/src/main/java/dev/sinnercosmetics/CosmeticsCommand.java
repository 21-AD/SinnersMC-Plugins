package dev.sinnercosmetics;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CosmeticsCommand implements CommandExecutor, TabCompleter {
    private final SinnerCosmeticsPlugin plugin;
    private final PackImporter importer;

    CosmeticsCommand(SinnerCosmeticsPlugin plugin, PackImporter importer) {
        this.plugin = plugin;
        this.importer = importer;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Use /" + label + " <menu|redeem|ticket|trade|equip|unequip|import|add>"));
            return true;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "menu" -> menu(sender);
                case "redeem" -> redeem(sender);
                case "ticket" -> ticket(sender, args);
                case "trade" -> trade(sender, args);
                case "equip" -> equip(sender, args);
                case "unequip" -> unequip(sender, args);
                case "import" -> importPack(sender, args);
                case "add" -> add(sender, args);
                default -> sender.sendMessage(Component.text("Unknown action. Use /" + label + " <menu|redeem|ticket|trade|equip|unequip|import|add>"));
            }
        } catch (SQLException | IOException | RuntimeException exception) {
            plugin.getLogger().severe("Cosmetics command failed: " + exception.getMessage());
            sender.sendMessage(Component.text("That cosmetics operation failed. Check the server log."));
        }
        return true;
    }

    private void menu(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can open the cosmetics menu."));
            return;
        }
        plugin.menu().open(player);
    }

    private void redeem(CommandSender sender) throws SQLException {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can redeem a ticket."));
            return;
        }
        plugin.redeem(player, player.getInventory().getItemInMainHand());
    }

    private void ticket(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 3) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics ticket <online-player> <cosmetic-id>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        CosmeticDefinition definition = plugin.catalog().get(args[2]);
        if (target == null || definition == null || definition.category() == CosmeticDefinition.Category.FUTURE_ITEMS) {
            sender.sendMessage(Component.text("Use an online player and a configured, redeemable cosmetic ID."));
            return;
        }
        ItemStack ticket = plugin.createTicket(definition, target);
        give(target, ticket);
        sender.sendMessage(Component.text("Issued a unique " + definition.name() + " ticket to " + target.getName() + "."));
    }

    private void trade(CommandSender sender, String[] args) throws SQLException, IOException {
        if (!(sender instanceof Player player) || args.length != 2) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics trade <cosmetic-id>"));
            return;
        }
        CosmeticDefinition definition = plugin.catalog().get(args[1]);
        if (definition == null || !definition.tradeable()) {
            sender.sendMessage(Component.text("That cosmetic is not configured as tradeable."));
            return;
        }
        boolean wasEquipped = definition.id().equals(plugin.storage().equipped(player.getUniqueId(), definition.slot()));
        if (!plugin.storage().trade(player.getUniqueId(), definition.id())) {
            sender.sendMessage(Component.text("You do not own that cosmetic."));
            return;
        }
        try {
            if (wasEquipped) {
                plugin.equipment().unequip(player, definition.slot());
            }
            give(player, plugin.createTicket(definition, player));
        } catch (SQLException | RuntimeException exception) {
            try {
                plugin.storage().restoreOwnership(player.getUniqueId(), definition.id());
            } catch (SQLException restoreFailure) {
                exception.addSuppressed(restoreFailure);
            }
            throw exception;
        } catch (IOException exception) {
            try {
                plugin.storage().restoreOwnership(player.getUniqueId(), definition.id());
            } catch (SQLException restoreFailure) {
                exception.addSuppressed(restoreFailure);
            }
            throw exception;
        }
        sender.sendMessage(Component.text("Your " + definition.name() + " is locked again; its new ticket can be traded."));
    }

    private void equip(CommandSender sender, String[] args) throws SQLException, IOException {
        if (!(sender instanceof Player player) || args.length != 2) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics equip <cosmetic-id>"));
            return;
        }
        CosmeticDefinition definition = plugin.catalog().get(args[1]);
        if (definition == null) {
            sender.sendMessage(Component.text("Unknown cosmetic ID."));
            return;
        }
        if (!plugin.equipment().equip(player, definition)) {
            sender.sendMessage(Component.text("You must unlock the cosmetic and equip the matching armor or tool."));
            return;
        }
        sender.sendMessage(Component.text(definition.name() + " equipped."));
    }

    private void unequip(CommandSender sender, String[] args) throws SQLException, IOException {
        if (!(sender instanceof Player player) || args.length != 2) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics unequip <head|chest|legs|feet|hand|off_hand|wings>"));
            return;
        }
        CosmeticDefinition.Slot slot;
        try {
            slot = CosmeticDefinition.parseSlot(args[1]);
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(Component.text("Unknown cosmetic equipment slot."));
            return;
        }
        if (slot == CosmeticDefinition.Slot.NONE) {
            sender.sendMessage(Component.text("That slot cannot be unequipped."));
            return;
        }
        plugin.equipment().unequip(player, slot);
        sender.sendMessage(Component.text("Cosmetic unequipped from " + slot.name().toLowerCase(Locale.ROOT) + "."));
    }

    private void importPack(CommandSender sender, String[] args) throws IOException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 2) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics import <file.zip|all>"));
            sender.sendMessage(Component.text("Place the ItemsAdder ZIP in plugins/SinnerCosmetics/imports first."));
            return;
        }
        if (!plugin.ecoItems().isAvailable()) {
            sender.sendMessage(Component.text("EcoItems must be installed before importing a pack."));
            return;
        }
        java.nio.file.Files.createDirectories(plugin.getDataFolder().toPath().resolve("imports"));
        List<java.nio.file.Path> staged;
        if (args[1].equalsIgnoreCase("all")) {
            PackImporter.ImportBatch batch = importer.importAll();
            staged = batch.staged();
            for (String failure : batch.failures()) {
                sender.sendMessage(Component.text("Skipped " + failure));
            }
            if (staged.isEmpty()) {
                sender.sendMessage(Component.text("No ZIP could be staged."));
                return;
            }
        } else {
            staged = List.of(importer.importPack(args[1]));
        }
        boolean migrated = importer.migrateWithEcoItems();
        for (java.nio.file.Path destination : staged) {
            sender.sendMessage(Component.text("ItemsAdder content staged in " + destination + "."));
        }
        if (migrated) {
            sender.sendMessage(Component.text("EcoItems migration command was dispatched. Check EcoItems logs, then reload EcoItems if requested."));
        } else {
            sender.sendMessage(Component.text("Staging succeeded, but EcoItems did not accept the migration command. Run /ecoitems migrate itemsadder as console."));
        }
    }

    private void add(CommandSender sender, String[] args) throws IOException {
        if (!admin(sender)) {
            return;
        }
        if (args.length < 6 || args.length > 7) {
            sender.sendMessage(Component.text("Usage: /sinnercosmetics add <id> <armor|tools|wings|future_items> <subsection> <slot> <ecoitem-id> [tradeable]"));
            return;
        }
        try {
            String id = args[1].toLowerCase(Locale.ROOT);
            CosmeticDefinition.Category category = CosmeticDefinition.parseCategory(args[2]);
            CosmeticDefinition.Slot slot = CosmeticDefinition.parseSlot(args[4]);
            String name = id.replace('_', ' ');
            boolean tradeable = false;
            if (args.length == 7) {
                if (!args[6].equalsIgnoreCase("true") && !args[6].equalsIgnoreCase("false")) {
                    sender.sendMessage(Component.text("The optional tradeable value must be true or false."));
                    return;
                }
                tradeable = Boolean.parseBoolean(args[6]);
            }
            CosmeticDefinition definition = new CosmeticDefinition(id, name, category, args[3], slot, args[5], tradeable);
            CosmeticCatalog.validateForCommand(definition);
            plugin.catalog().add(definition);
            sender.sendMessage(Component.text("Added cosmetic " + id + " to cosmetics.yml."));
        } catch (IllegalArgumentException exception) {
            sender.sendMessage(Component.text("Cosmetic was not added: " + exception.getMessage()));
        }
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("sinnercosmetics.admin")) {
            return true;
        }
        sender.sendMessage(Component.text("You do not have permission to use this command."));
        return false;
    }

    private static void give(Player player, ItemStack item) {
        var overflow = player.getInventory().addItem(item);
        overflow.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("menu", "redeem", "ticket", "trade", "equip", "unequip", "import", "add").stream()
                .filter(value -> value.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && List.of("trade", "equip").contains(args[0].toLowerCase(Locale.ROOT))) {
            return plugin.catalog().all().stream().map(CosmeticDefinition::id)
                .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && "unequip".equalsIgnoreCase(args[0])) {
            return List.of("head", "chest", "legs", "feet", "hand", "off_hand", "wings").stream()
                .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && "ticket".equalsIgnoreCase(args[0])) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && "ticket".equalsIgnoreCase(args[0])) {
            return plugin.catalog().all().stream().map(CosmeticDefinition::id)
                .filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && "add".equalsIgnoreCase(args[0])) {
            return List.of("ARMOR", "TOOLS", "WINGS", "FUTURE_ITEMS").stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 5 && "add".equalsIgnoreCase(args[0])) {
            return List.of("HEAD", "CHEST", "LEGS", "FEET", "HAND", "OFF_HAND", "WINGS", "NONE").stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(args[4].toLowerCase(Locale.ROOT))).toList();
        }
        return new ArrayList<>();
    }
}
