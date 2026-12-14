package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class DuplicateMonitor {
    private final SinnerCredPlugin plugin;
    private final CommandRegistry commands;
    private final DuplicateCaseStore store;

    DuplicateMonitor(SinnerCredPlugin plugin, CommandRegistry commands, TokenDatabase database) {
        this.plugin = plugin;
        this.commands = commands;
        this.store = new DuplicateCaseStore(database.connection());
    }

    void observe(String token, String details, Set<UUID> holders) throws SQLException {
        observe(token, details, holders, 2);
    }

    void observe(String token, String details, Set<UUID> holders, int copies) throws SQLException {
        DuplicateCaseStore.Case found = store.observe(token, details, System.currentTimeMillis(), copies);
        if (found == null) {
            return;
        }
        plugin.getLogger().warning("Duplicate token case " + found.id() + ": " + token + " - " + details);
        SinnerCredPlugin.CreditTokenRecord record = plugin.getCreditRecord(token);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission("sinnercred.admin")) {
                if (record != null && SinnerCredPlugin.isConsumedStatus(record.status())
                    && plugin.getConfig().getBoolean("anti-dupe.consumed-token-cleanup.enabled", true)) {
                    plugin.messages().send(player, "consumed-token-detected", "token", token,
                        "command", commands.mainLabel(), "cleanup-command",
                        plugin.getConfig().getString("anti-dupe.consumed-token-cleanup.command", "cleanup"));
                } else {
                    plugin.messages().send(player, "case-detected", "case", found.id(), "token", token,
                        "copies", Integer.toString(found.copies()), "command", commands.mainLabel());
                }
            }
            if (plugin.getConfig().getBoolean("anti-dupe.notify-players", true)
                && holders.contains(player.getUniqueId()) && (record == null || !SinnerCredPlugin.isConsumedStatus(record.status()))) {
                plugin.messages().send(player, "duplicate-warning");
            }
        }
    }

    void finishScan(Set<String> seen) throws SQLException {
        store.finishScan(seen);
        settleVotes();
    }

    void command(CommandSender sender, String action, String[] args) {
        try {
            plugin.withFreshDatabaseState(() -> {
                switch (action) {
                    case "cases" -> cases(sender, args);
                    case "confirm" -> confirm(sender, args);
                    case "dismiss" -> dismiss(sender, args);
                    case "infractions" -> infractions(sender, args);
                    case "votes" -> votes(sender);
                    case "vote" -> vote(sender, args);
                    case "cleanup" -> cleanup(sender, args);
                    default -> throw new IllegalArgumentException("Unknown duplicate command: " + action);
                }
                return null;
            });
        } catch (SQLException exception) {
            plugin.getLogger().severe("Duplicate tracking database operation failed: " + exception.getMessage());
            plugin.messages().send(sender, "transaction-failed");
            plugin.getServer().getPluginManager().disablePlugin(plugin);
        }
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("sinnercred.admin")) {
            return true;
        }
        plugin.messages().send(sender, "no-permission");
        return false;
    }

    private void cases(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        int page = 1;
        if (args.length > 2) {
            plugin.messages().send(sender, "cases-usage", "command", commands.mainLabel());
            return;
        }
        if (args.length == 2) {
            try {
                page = Integer.parseInt(args[1]);
            } catch (NumberFormatException exception) {
                plugin.messages().send(sender, "cases-usage", "command", commands.mainLabel());
                return;
            }
            if (page < 1) {
                plugin.messages().send(sender, "cases-usage", "command", commands.mainLabel());
                return;
            }
        }
        List<DuplicateCaseStore.Case> cases = store.unconfirmedCases(page);
        if (cases.isEmpty()) {
            plugin.messages().send(sender, "case-none");
        }
        for (var item : cases) {
            plugin.messages().send(sender, "case-entry", "case", item.id(), "token", item.token(),
                "copies", Integer.toString(item.copies()), "details", item.details());
        }
    }

    private OfflinePlayer knownPlayer(CommandSender sender, String name) {
        OfflinePlayer player = Bukkit.getOfflinePlayerIfCached(name);
        if (player == null || player.getName() == null) {
            plugin.messages().send(sender, "player-not-found", "player", name);
            return null;
        }
        return player;
    }

    private void confirm(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 3) {
            plugin.messages().send(sender, "case-usage", "command", commands.mainLabel());
            return;
        }
        OfflinePlayer target = knownPlayer(sender, args[2]);
        if (target == null) {
            return;
        }
        boolean enabled = plugin.getConfig().getBoolean("anti-dupe.vote.enabled", false);
        String voteAlias = commands.mainAlias("vote");
        if (enabled && (!commands.mainEnabled() || voteAlias == null)) {
            plugin.getLogger().severe("Voting is enabled but the vote command is disabled; case confirmation was refused.");
            plugin.messages().send(sender, "transaction-failed");
            return;
        }
        int threshold = Math.max(1, plugin.getConfig().getInt("anti-dupe.vote.threshold", 3));
        int seconds = Math.max(30, plugin.getConfig().getInt("anti-dupe.vote.duration-seconds", 300));
        int minimum = Math.max(1, plugin.getConfig().getInt("anti-dupe.vote.minimum-votes", 3));
        var result = store.confirm(args[1], target.getUniqueId(), target.getName(), sender.getName(),
            enabled, threshold, System.currentTimeMillis() + seconds * 1000L, minimum);
        if (result == null) {
            plugin.messages().send(sender, "case-not-found");
            return;
        }
        String count = Integer.toString(result.infractions());
        plugin.messages().send(sender, "case-confirmed", "case", args[1], "player", target.getName(), "count", count);
        Player online = target.getPlayer();
        if (online != null && plugin.getConfig().getBoolean("anti-dupe.notify-players", true)) {
            plugin.messages().send(online, "case-confirmed-player", "count", count);
        }
        for (String command : plugin.getConfig().getStringList("anti-dupe.punishments." + count)) {
            String formatted = command.replace("{player}", target.getName())
                .replace("{uuid}", target.getUniqueId().toString()).replace("{count}", count);
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted)) {
                plugin.getLogger().warning("Configured infraction punishment command failed: " + formatted);
            }
        }
        if (result.voteId() != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.messages().send(player, "vote-start", "player", target.getName(),
                    "command", commands.mainLabel() + " " + voteAlias, "vote", result.voteId());
            }
        }
    }

    private void dismiss(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 2) {
            plugin.messages().send(sender, "case-dismiss-usage", "command", commands.mainLabel());
            return;
        }
        if (store.dismiss(args[1], sender.getName())) {
            plugin.messages().send(sender, "case-dismissed", "case", args[1]);
        } else {
            plugin.messages().send(sender, "case-not-found");
        }
    }

    private void infractions(CommandSender sender, String[] args) throws SQLException {
        if (!admin(sender)) {
            return;
        }
        if (args.length != 2) {
            plugin.messages().send(sender, "infraction-usage", "command", commands.mainLabel());
            return;
        }
        OfflinePlayer target = knownPlayer(sender, args[1]);
        if (target != null) {
            plugin.messages().send(sender, "infraction-count", "player", target.getName(),
                "count", Integer.toString(store.infractions(target.getUniqueId())));
            for (var item : store.confirmedCases(target.getUniqueId())) {
                plugin.messages().send(sender, "infraction-entry", "case", item.id(), "token", item.token(),
                    "seen", Instant.ofEpochMilli(item.detectedAt()).toString(), "details", item.details(),
                    "admin", item.confirmedBy(), "vote", item.voteStatus() == null ? "none" : item.voteStatus());
            }
        }
    }

    private void votes(CommandSender sender) throws SQLException {
        List<DuplicateCaseStore.Vote> votes = store.votes("OPEN");
        if (votes.isEmpty()) {
            plugin.messages().send(sender, "vote-none");
        }
        for (var vote : votes) {
            plugin.messages().send(sender, "vote-entry", "vote", vote.id(), "player", vote.name(),
                "ends", Instant.ofEpochMilli(vote.endsAt()).toString());
        }
    }

    private void cleanup(CommandSender sender, String[] args) {
        if (!plugin.getConfig().getBoolean("anti-dupe.consumed-token-cleanup.enabled", true)) {
            plugin.messages().send(sender, "cleanup-disabled");
            return;
        }
        String cleanupCommand = plugin.getConfig().getString("anti-dupe.consumed-token-cleanup.command", "cleanup");
        if (args.length != 3 || !(args[2].equalsIgnoreCase("remove") || args[2].equalsIgnoreCase("keep"))) {
            plugin.messages().send(sender, "cleanup-usage", "command", commands.mainLabel(),
                "cleanup-command", cleanupCommand);
            return;
        }
        String token = args[1].toLowerCase(java.util.Locale.ROOT);
        boolean remove = args[2].equalsIgnoreCase("remove");
        boolean allowed = remove
            ? admin(sender)
            : sender.hasPermission("sinnercred.admin")
                || sender instanceof Player player && plugin.hasTokenInInventory(player, token);
        if (!allowed) {
            if (!sender.hasPermission("sinnercred.admin")) {
                plugin.messages().send(sender, "no-permission");
            }
            return;
        }
        SinnerCredPlugin.CreditTokenRecord record = plugin.getCreditRecord(token);
        if (record == null) {
            plugin.messages().send(sender, "record-not-found", "token", token);
            return;
        }
        if (!SinnerCredPlugin.isConsumedStatus(record.status())) {
            plugin.messages().send(sender, "cleanup-not-consumed");
            return;
        }
        int count = plugin.resolveConsumedTokenItems(token, remove, sender.getName());
        if (count < 0) {
            plugin.messages().send(sender, "transaction-failed");
            return;
        }
        plugin.messages().send(sender, "cleanup-complete", "token", token,
            "action", remove ? "removed" : "kept as consumed", "count", Integer.toString(count));
    }

    private void vote(CommandSender sender, String[] args) throws SQLException {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return;
        }
        if (args.length != 3) {
            plugin.messages().send(sender, "vote-usage", "command", commands.mainLabel());
            return;
        }
        if (!plugin.getConfig().getBoolean("anti-dupe.vote.enabled", false)) {
            plugin.messages().send(sender, "vote-rejected", "reason", "voting is disabled");
            return;
        }
        var result = store.vote(args[1], player.getUniqueId(), args[2].toLowerCase(java.util.Locale.ROOT), System.currentTimeMillis());
        if (result == DuplicateCaseStore.VoteResult.ACCEPTED) {
            plugin.messages().send(player, "vote-accepted");
        } else {
            plugin.messages().send(player, "vote-rejected", "reason", result.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        }
    }

    void settleVotes() throws SQLException {
        if (!plugin.getConfig().getBoolean("anti-dupe.vote.enabled", false)) {
            return;
        }
        for (var vote : store.votes("OPEN")) {
            if (vote.endsAt() > System.currentTimeMillis()) {
                continue;
            }
            var tally = store.tally(vote.id());
            String status = tally.ban() + tally.keep() < vote.minimumVotes() ? "NO_QUORUM"
                : tally.ban() > tally.keep() ? "BAN_PENDING" : "KEEP";
            if (status.equals("KEEP")) {
                plugin.applyKeptDuplicateVote(vote);
            } else {
                store.setVoteStatus(vote.id(), "OPEN", status);
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.messages().send(player, "vote-result", "player", vote.name(), "result", status,
                    "ban", Integer.toString(tally.ban()), "keep", Integer.toString(tally.keep()));
            }
        }
        for (var vote : store.votes("BAN_PENDING")) {
            OfflinePlayer player = Bukkit.getOfflinePlayer(vote.accused());
            String reason = plugin.getConfig().getString("anti-dupe.vote.ban-reason", "Community vote: credit token duplication");
            if (!player.isBanned() && player.ban(reason, (Date) null, "SinnerCred vote") == null) {
                plugin.getLogger().severe("Could not ban " + vote.accused() + " after vote " + vote.id());
                continue;
            }
            Player online = player.getPlayer();
            if (online != null) {
                online.kickPlayer(reason);
            }
            store.setVoteStatus(vote.id(), "BAN_PENDING", "BANNED");
        }
    }
}
