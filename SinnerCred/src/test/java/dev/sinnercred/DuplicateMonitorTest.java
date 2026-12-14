package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DuplicateMonitorTest {
    @TempDir Path directory;

    @Test
    void expiredVotesRequireQuorumAndPendingBanCanBeRetried() throws Exception {
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            UUID accused = UUID.randomUUID();
            UUID other = UUID.randomUUID();
            UUID thirdPlayer = UUID.randomUUID();
            database.save(Map.of(), Map.of(), Map.of(
                "one", token("one", accused),
                "two", token("two", other),
                "three", token("three", thirdPlayer)));
            var incident = store.observe("one", "two copies", 1);
            String vote = store.confirm(incident.id(), accused, "Player", "Admin", true, 1, 1, 2).voteId();
            store.vote(vote, UUID.randomUUID(), "ban", 0);

            var second = store.observe("two", "two copies", 2);
            String banVote = store.confirm(second.id(), other, "Other", "Admin", true, 1, 1, 1).voteId();
            store.vote(banVote, UUID.randomUUID(), "ban", 0);

            var third = store.observe("three", "two copies", 3);
            String tieVote = store.confirm(third.id(), thirdPlayer, "Third", "Admin", true, 1, 1, 2).voteId();
            store.vote(tieVote, UUID.randomUUID(), "ban", 0);
            store.vote(tieVote, UUID.randomUUID(), "keep", 0);

            SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
            YamlConfiguration config = new YamlConfiguration();
            config.set("anti-dupe.vote.enabled", true);
            when(plugin.getConfig()).thenReturn(config);
            when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
            doAnswer(invocation -> {
                DuplicateCaseStore.Vote keptVote = invocation.getArgument(0);
                store.setVoteStatus(keptVote.id(), "OPEN", "KEEP");
                return null;
            }).when(plugin).applyKeptDuplicateVote(any(DuplicateCaseStore.Vote.class));
            DuplicateMonitor monitor = new DuplicateMonitor(plugin, mock(CommandRegistry.class), database);
            OfflinePlayer target = mock(OfflinePlayer.class);
            try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of());
                bukkit.when(() -> Bukkit.getOfflinePlayer(other)).thenReturn(target);
                monitor.finishScan(Set.of());
                assertEquals(1, store.votes("NO_QUORUM").size());
                assertEquals(1, store.votes("KEEP").size());
                assertEquals(1, store.votes("BAN_PENDING").size());
                when(target.isBanned()).thenReturn(true);
                monitor.finishScan(Set.of());
                assertEquals(1, store.votes("BANNED").size());
                assertEquals(0, store.votes("BAN_PENDING").size());
            }
        }
    }

    @Test
    void cleanupCommandRemovesOnlyAConsumedTokenWhenEnabled() throws Exception {
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
            YamlConfiguration config = new YamlConfiguration();
            config.set("anti-dupe.consumed-token-cleanup.enabled", true);
            config.set("anti-dupe.consumed-token-cleanup.command", "purge");
            when(plugin.getConfig()).thenReturn(config);
            String id = UUID.randomUUID().toString();
            doAnswer(invocation -> {
                TokenDatabase.SqlOperation<?> operation = invocation.getArgument(0);
                return operation.run();
            }).when(plugin).withFreshDatabaseState(any());
            when(plugin.getCreditRecord(id)).thenReturn(new SinnerCredPlugin.CreditTokenRecord(id,
                UUID.randomUUID(), "Player", 5, "Player", 1, 2, "CONSUMED", "withdraw",
                "Player", "world", "Redeemed", "", 2));
            when(plugin.resolveConsumedTokenItems(id, true, "Admin")).thenReturn(2);
            when(plugin.messages()).thenReturn(mock(ChatMessages.class));
            CommandSender sender = mock(CommandSender.class);
            when(sender.getName()).thenReturn("Admin");
            when(sender.hasPermission("sinnercred.admin")).thenReturn(true);

            new DuplicateMonitor(plugin, mock(CommandRegistry.class), database)
                .command(sender, "cleanup", new String[] {"purge", id, "remove"});

            verify(plugin).resolveConsumedTokenItems(id, true, "Admin");
        }
    }

    private SinnerCredPlugin.CreditTokenRecord token(String token, UUID owner) {
        return new SinnerCredPlugin.CreditTokenRecord(token, owner, "Player", 5, "",
            1, 0, "ACTIVE", "withdraw", "Player", "world", "Created", "", 1);
    }
}
