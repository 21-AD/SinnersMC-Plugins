package dev.sinnercred;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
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
            var incident = store.observe("one", "two copies", 1);
            String vote = store.confirm(incident.id(), accused, "Player", "Admin", true, 1, 1, 2).voteId();
            store.vote(vote, UUID.randomUUID(), "ban", 0);

            var second = store.observe("two", "two copies", 2);
            UUID other = UUID.randomUUID();
            String banVote = store.confirm(second.id(), other, "Other", "Admin", true, 1, 1, 1).voteId();
            store.vote(banVote, UUID.randomUUID(), "ban", 0);

            var third = store.observe("three", "two copies", 3);
            String tieVote = store.confirm(third.id(), UUID.randomUUID(), "Third", "Admin", true, 1, 1, 2).voteId();
            store.vote(tieVote, UUID.randomUUID(), "ban", 0);
            store.vote(tieVote, UUID.randomUUID(), "keep", 0);

            SinnerCredPlugin plugin = mock(SinnerCredPlugin.class);
            YamlConfiguration config = new YamlConfiguration();
            config.set("anti-dupe.vote.enabled", true);
            when(plugin.getConfig()).thenReturn(config);
            when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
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
}
