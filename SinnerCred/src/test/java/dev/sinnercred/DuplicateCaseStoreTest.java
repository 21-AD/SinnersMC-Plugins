package dev.sinnercred;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DuplicateCaseStoreTest {
    @TempDir Path directory;

    @Test
    void confirmedCasesTriggerVoteAndExcludeAccusedAcrossRestart() throws Exception {
        UUID accused = UUID.randomUUID();
        UUID voter = UUID.randomUUID();
        String voteId;
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            database.save(java.util.Map.of(), java.util.Map.of(), java.util.Map.of("token",
                new SinnerCredPlugin.CreditTokenRecord("token", accused, "Player", 5, "",
                    1, 0, "ACTIVE", "withdraw", "Player", "world", "Created", "", 1)));
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            for (int count = 1; count <= 3; count++) {
                var incident = store.observe("token", "two inventories", count);
                assertNotNull(incident);
                assertNull(store.observe("token", "same incident", count));
                var result = store.confirm(incident.id(), accused, "Player", "Admin", true, 3, 10_000, 2);
                assertEquals(count, result.infractions());
                assertNull(store.confirm(incident.id(), accused, "Player", "Admin", true, 3, 10_000, 2));
                if (count < 3) {
                    assertNull(result.voteId());
                } else {
                    assertNotNull(result.voteId());
                }
                store.finishScan(Set.of());
            }
            voteId = store.votes("OPEN").getFirst().id();
            assertEquals(DuplicateCaseStore.VoteResult.ACCUSED, store.vote(voteId, accused, "ban", 1));
            assertEquals(DuplicateCaseStore.VoteResult.ACCEPTED, store.vote(voteId, voter, "keep", 1));
            assertEquals(DuplicateCaseStore.VoteResult.ALREADY_VOTED, store.vote(voteId, voter, "ban", 1));
            assertEquals(DuplicateCaseStore.VoteResult.CLOSED, store.vote(voteId, UUID.randomUUID(), "ban", 10_000));
        }
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            assertEquals(3, store.infractions(accused));
            assertEquals(3, store.confirmedCases(accused).size());
            assertEquals("OPEN", store.confirmedCases(accused).getFirst().voteStatus());
            assertEquals(1, store.tally(voteId).keep());
            assertEquals(2, store.votes("OPEN").getFirst().minimumVotes());
            assertEquals(DuplicateCaseStore.VoteResult.ALREADY_VOTED, store.vote(voteId, voter, "ban", 1));
        }
    }

    @Test
    void disablingVotingStillRecordsConfirmedInfractions() throws Exception {
        UUID accused = UUID.randomUUID();
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            database.save(java.util.Map.of(), java.util.Map.of(), java.util.Map.of("token",
                new SinnerCredPlugin.CreditTokenRecord("token", accused, "Player", 5, "",
                    1, 0, "ACTIVE", "withdraw", "Player", "world", "Created", "", 1)));
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            var incident = store.observe("token", "evidence", 1);
            var confirmation = store.confirm(incident.id(), accused, "Player", "Admin", false, 1, 100, 1);
            assertEquals(1, confirmation.infractions());
            assertNull(confirmation.voteId());
            assertTrue(store.votes("OPEN").isEmpty());
        }
    }

    @Test
    void unconfirmedCasesAreAccessibleOnLaterPages() throws Exception {
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            for (int i = 0; i < 21; i++) {
                store.observe("token" + i, "two copies", i);
            }
            assertEquals(20, store.unconfirmedCases(1).size());
            assertEquals(1, store.unconfirmedCases(2).size());
            assertEquals(0, store.unconfirmedCases(3).size());
        }
    }

    @Test
    void duplicateCasesStayActiveAcrossBackendScansUntilObservationsExpire() throws Exception {
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            long firstSeen = 1_000_000L;
            var incident = store.observe("shared-token", "two copies", firstSeen, 2);

            store.finishScan(Set.of(), firstSeen + 30_000L);
            assertNull(store.observe("shared-token", "same case on another backend", firstSeen + 30_000L, 2));

            store.finishScan(Set.of(), firstSeen + 120_001L);
            var reopened = store.observe("shared-token", "new case after copies disappeared",
                firstSeen + 120_002L, 2);
            assertNotNull(reopened);
            assertNotEquals(incident.id(), reopened.id());
        }
    }

    @Test
    void dismissingCasePreventsAnInfraction() throws Exception {
        UUID accused = UUID.randomUUID();
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            var incident = store.observe("token", "two copies", 1);
            assertTrue(store.dismiss(incident.id(), "Admin"));
            assertFalse(store.dismiss(incident.id(), "Admin"));
            assertNull(store.confirm(incident.id(), accused, "Player", "Admin", true, 1, 100, 1));
            assertEquals(0, store.infractions(accused));
            assertTrue(store.unconfirmedCases(1).isEmpty());
        }
    }

    @Test
    void keepsTheLargestObservedCopyCountForVoteSettlement() throws Exception {
        UUID accused = UUID.randomUUID();
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            database.save(java.util.Map.of(), java.util.Map.of(), java.util.Map.of("token",
                new SinnerCredPlugin.CreditTokenRecord("token", accused, "Player", 5, "",
                    1, 0, "ACTIVE", "withdraw", "Player", "world", "Created", "", 1)));
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            var incident = store.observe("token", "two copies", 1, 2);
            assertNull(store.observe("token", "five copies", 2, 5));
            assertEquals(5, store.unconfirmedCases(1).getFirst().copies());

            var confirmation = store.confirm(incident.id(), accused, "Player", "Admin", true, 1, 100, 1);
            var vote = store.votes("OPEN").getFirst();
            assertEquals(incident.token(), vote.token());
            assertEquals(5, vote.copies());
            assertEquals(confirmation.voteId(), vote.id());
        }
    }

    @Test
    void consumedTokensCannotStartKeepVotes() throws Exception {
        UUID accused = UUID.randomUUID();
        try (TokenDatabase database = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            database.save(java.util.Map.of(), java.util.Map.of(), java.util.Map.of("token",
                new SinnerCredPlugin.CreditTokenRecord("token", accused, "Player", 5, "Player",
                    1, 2, "CONSUMED", "withdraw", "Player", "world", "Redeemed", "", 2)));
            DuplicateCaseStore store = new DuplicateCaseStore(database.connection());
            var incident = store.observe("token", "three consumed copies", 3, 3);

            var confirmation = store.confirm(incident.id(), accused, "Player", "Admin", true, 1, 100, 1);

            assertNotNull(confirmation);
            assertNull(confirmation.voteId());
        }
    }
}
