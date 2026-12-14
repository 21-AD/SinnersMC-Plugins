package dev.sinnerdupeguard;

import dev.sinnerdupeguard.api.TokenInfo;
import dev.sinnerdupeguard.api.TokenStatus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

final class DupeGuardCommand implements CommandExecutor, TabCompleter {
    private final DupeGuardPlugin plugin;
    private final DupeStorage storage;

    DupeGuardCommand(DupeGuardPlugin plugin, DupeStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Use /" + label + " <tag|register|give|inspect|cases|resolve|vote|confirm|infractions>"));
            return true;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "tag" -> tag(sender, args);
                case "register" -> register(sender, args);
                case "give" -> give(sender, args);
                case "inspect" -> inspect(sender, args);
                case "cases" -> cases(sender, args);
                case "resolve" -> resolve(sender, args);
                case "vote" -> vote(sender, args);
                case "confirm" -> confirm(sender, args);
                case "infractions" -> infractions(sender, args);
                default -> sender.sendMessage(Component.text("Unknown action. Use /" + label + " <tag|register|give|inspect|cases|resolve|vote|confirm|infractions>"));
            }
        } catch (SQLException | IOException | RuntimeException exception) {
            plugin.getLogger().severe("Anti-dupe command failed: " + exception.getMessage());
            sender.sendMessage(Component.text("The anti-dupe operation failed. Check the server log."));
        }
        return true;
    }

    private void tag(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (!(sender instanceof Player player) || args.length > 2) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard tag [item-type] (hold one item)"));
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir() || held.getAmount() != 1) {
            sender.sendMessage(Component.text("Hold exactly one non-air item."));
            return;
        }
        if (plugin.tokenId(held) != null) {
            sender.sendMessage(Component.text("This item already has a dupe-guard token."));
            return;
        }
        String type = args.length == 2 ? args[1] : "registered:hand";
        player.getInventory().setItemInMainHand(plugin.issue(held, type, player.getUniqueId()));
        sender.sendMessage(Component.text("Tagged item with a unique, hidden anti-dupe token."));
    }

    private void register(CommandSender sender, String[] args) throws IOException {
        if (!admin(sender)) {
            return;
        }
        if (!(sender instanceof Player player) || args.length != 2 || !validKey(args[1])) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard register <key> (hold one item)"));
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir() || item.getAmount() != 1 || plugin.tokenId(item) != null) {
            sender.sendMessage(Component.text("Hold exactly one untagged non-air item."));
            return;
        }
        String serialized = Base64.getEncoder().encodeToString(item.serializeAsBytes());
        plugin.getConfig().set("templates." + args[1], serialized);
        plugin.saveConfig();
        sender.sendMessage(Component.text("Registered template " + args[1] + ". Issue protected copies with /sinnerdupeguard give " + args[1] + " <player>."));
    }

    private void give(CommandSender sender, String[] args) throws SQLException, IOException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 3 || !validKey(args[1])) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard give <key> <player>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            sender.sendMessage(Component.text("That player must be online."));
            return;
        }
        String encoded = plugin.getConfig().getString("templates." + args[1]);
        if (encoded == null) {
            sender.sendMessage(Component.text("No template is registered as " + args[1] + "."));
            return;
        }
        ItemStack template;
        try {
            template = ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded));
        } catch (IllegalArgumentException exception) {
            throw new IOException("Registered item template is invalid: " + args[1], exception);
        }
        ItemStack issued = plugin.issue(template, "registered:" + args[1], target.getUniqueId());
        if (target.getInventory().addItem(issued).values().stream().findFirst().isPresent()) {
            target.getWorld().dropItemNaturally(target.getLocation(), issued);
        }
        sender.sendMessage(Component.text("Issued a uniquely tokenized " + args[1] + " to " + target.getName() + "."));
    }

    private void inspect(CommandSender sender, String[] args) throws SQLException {
        if (args.length == 1 && sender instanceof Player player) {
            var record = plugin.inspect(player.getInventory().getItemInMainHand());
            if (record.isEmpty()) {
                sender.sendMessage(Component.text("The held item has no recognized anti-dupe token."));
            } else {
                showToken(sender, record.get());
            }
            return;
        }
        if (args.length == 2) {
            TokenInfo record = storage.token(args[1]);
            if (record == null) {
                sender.sendMessage(Component.text("No record exists for that token."));
            } else {
                showToken(sender, record);
            }
            return;
        }
        sender.sendMessage(Component.text("Usage: /sinnerdupeguard inspect [token-id]"));
    }

    private void cases(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 1) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard cases"));
            return;
        }
        List<DupeStorage.Case> cases = storage.openCases();
        if (cases.isEmpty()) {
            sender.sendMessage(Component.text("There are no open duplicate item cases."));
            return;
        }
        sender.sendMessage(Component.text("Open duplicate item cases:"));
        for (DupeStorage.Case item : cases) {
            sender.sendMessage(Component.text(item.tokenId() + " | " + item.itemType() + " | "
                + item.copies() + " copies | owner " + item.ownerId() + " | " + item.details())
                .clickEvent(ClickEvent.runCommand("/sinnerdupeguard inspect " + item.tokenId())));
        }
    }

    private void resolve(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 3 || !(args[2].equalsIgnoreCase("keep") || args[2].equalsIgnoreCase("revoke")
            || args[2].equalsIgnoreCase("dismiss"))) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard resolve <token-id> <keep|revoke|dismiss>"));
            return;
        }
        String decision = args[2].toLowerCase(Locale.ROOT);
        String resolved = storage.resolve(args[1], decision);
        if (resolved == null) {
            sender.sendMessage(Component.text("No open case exists for that token."));
            return;
        }
        sender.sendMessage(Component.text("Case resolved: " + decision + "."));
        if ("revoke".equals(decision)) {
            plugin.purgeVisible(args[1]);
            sender.sendMessage(Component.text("If staff identify a responsible player, use /sinnerdupeguard confirm "
                + args[1] + " <player> to record the infraction and run configured punishments."));
        } else if ("keep".equals(decision)) {
            TokenInfo record = storage.token(args[1]);
            if (record != null) {
                sender.sendMessage(Component.text("Allowed copies updated to " + record.allowedCopies()
                    + "; remaining uses set to " + record.remainingUses() + "."));
            }
        }
    }

    private void vote(CommandSender sender, String[] args) throws SQLException {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can vote."));
            return;
        }
        if (!plugin.getConfig().getBoolean("anti-dupe.vote.enabled", true)) {
            sender.sendMessage(Component.text("Duplicate-case voting is disabled."));
            return;
        }
        if (args.length != 3 || !(args[2].equalsIgnoreCase("keep") || args[2].equalsIgnoreCase("revoke"))) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard vote <token-id> <keep|revoke>"));
            return;
        }
        String id = args[1];
        String choice = args[2].toLowerCase(Locale.ROOT);
        DupeStorage.Case caseBeforeVote = storage.openCase(id);
        int threshold = Math.max(1, plugin.getConfig().getInt("anti-dupe.vote.threshold", 3));
        DupeStorage.VoteResult result = storage.vote(id, player.getUniqueId(), choice, threshold);
        if (!result.accepted()) {
            sender.sendMessage(Component.text(caseBeforeVote == null
                ? "No open case exists for that token."
                : "You have already voted on that case."));
            return;
        }
        if (result.decision() == null) {
            sender.sendMessage(Component.text("Vote recorded. Keep: " + result.keepVotes() + ", revoke: " + result.revokeVotes() + "."));
            return;
        }
        String resolved = storage.resolve(id, result.decision());
        sender.sendMessage(Component.text("The case reached its " + result.decision() + " threshold."));
        if (resolved != null && "revoke".equals(result.decision())) {
            plugin.purgeVisible(id);
            sender.sendMessage(Component.text("Staff may use /sinnerdupeguard confirm " + id
                + " <player> if they identify a responsible player."));
        }
        if (resolved != null && "keep".equals(result.decision())) {
            TokenInfo record = storage.token(id);
            if (record != null) {
                sender.sendMessage(Component.text("Allowed copies updated to " + record.allowedCopies()
                    + "; remaining uses set to " + record.remainingUses() + "."));
            }
        }
    }

    private void confirm(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 3) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard confirm <revoked-token-id> <known-player>"));
            return;
        }
        Player onlineTarget = Bukkit.getPlayerExact(args[2]);
        OfflinePlayer target = onlineTarget == null ? Bukkit.getOfflinePlayerIfCached(args[2]) : onlineTarget;
        if (target == null || target.getName() == null) {
            sender.sendMessage(Component.text("That player must be online or have joined this server before."));
            return;
        }
        DupeStorage.Confirmation result = storage.confirm(args[1], target.getUniqueId(), target.getName(), sender.getName());
        if (!result.confirmed()) {
            sender.sendMessage(Component.text("No revoked case exists for that token, or it has already been confirmed."));
            return;
        }
        sender.sendMessage(Component.text("Recorded confirmed infraction " + result.infractions() + " for "
            + target.getName() + "."));
        runPunishments(target.getUniqueId(), target.getName(), result.infractions());
    }

    private void infractions(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 2) {
            sender.sendMessage(Component.text("Usage: /sinnerdupeguard infractions <known-player>"));
            return;
        }
        Player onlineTarget = Bukkit.getPlayerExact(args[1]);
        OfflinePlayer target = onlineTarget == null ? Bukkit.getOfflinePlayerIfCached(args[1]) : onlineTarget;
        if (target == null || target.getName() == null) {
            sender.sendMessage(Component.text("That player must be online or have joined this server before."));
            return;
        }
        sender.sendMessage(Component.text(target.getName() + " has " + storage.infractions(target.getUniqueId())
            + " confirmed anti-dupe infraction(s)."));
    }

    private void runPunishments(UUID id, String name, int count) {
        for (String configured : plugin.getConfig().getStringList("anti-dupe.punishments")) {
            String formatted = configured.replace("{player}", name).replace("{uuid}", id.toString())
                .replace("{count}", Integer.toString(count));
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted)) {
                plugin.getLogger().warning("Configured anti-dupe punishment command failed: " + formatted);
            }
        }
    }

    private void showToken(CommandSender sender, TokenInfo record) {
        String redeemer = record.redeemerId() == null ? "none" : record.redeemerId().toString();
        sender.sendMessage(Component.text("Token " + record.tokenId() + " | type " + record.itemType()
            + " | status " + record.status() + " | copies allowed " + record.allowedCopies()
            + " | uses remaining " + record.remainingUses() + " | observed " + record.observedCopies()
            + " | owner " + record.ownerId() + " | last redeemer " + redeemer));
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("sinnerdupeguard.admin")) {
            return true;
        }
        sender.sendMessage(Component.text("You do not have permission to use this command."));
        return false;
    }

    private boolean validKey(String key) {
        return key.matches("[A-Za-z0-9_.-]{1,64}");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("tag", "register", "give", "inspect", "cases", "resolve", "vote", "confirm", "infractions").stream()
                .filter(value -> value.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && "give".equalsIgnoreCase(args[0])) {
            return plugin.getConfig().getConfigurationSection("templates") == null ? List.of()
                : new ArrayList<>(plugin.getConfig().getConfigurationSection("templates").getKeys(false)).stream()
                    .filter(value -> value.startsWith(args[1])).toList();
        }
        if (args.length == 3 && "resolve".equalsIgnoreCase(args[0])) {
            return List.of("keep", "revoke", "dismiss").stream().filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && "vote".equalsIgnoreCase(args[0])) {
            return List.of("keep", "revoke").stream().filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 3 && "confirm".equalsIgnoreCase(args[0])) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
