package dev.sinnerdupeguard;

import dev.sinnerdupeguard.api.TokenStatus;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeStorageTest {
    @TempDir
    Path tempDir;

    @Test
    void consumptionIsSingleUseAndIdempotentByOperation() throws Exception {
        try (DupeStorage storage = openStorage()) {
            UUID owner = UUID.randomUUID();
            UUID redeemer = UUID.randomUUID();
            storage.issue("token-1", "registered:test", owner);

            assertTrue(storage.consume("token-1", redeemer, "use:one"));
            assertTrue(storage.consume("token-1", redeemer, "use:one"));
            assertFalse(storage.consume("token-1", redeemer, "use:two"));
            assertFalse(storage.consume("token-1", UUID.randomUUID(), "use:one"));
            assertEquals(TokenStatus.CONSUMED, storage.token("token-1").status());
            assertEquals(0, storage.token("token-1").remainingUses());
        }
    }

    @Test
    void keepingDuplicateCaseIncreasesAllowedCopiesAndUses() throws Exception {
        try (DupeStorage storage = openStorage()) {
            String token = "token-2";
            UUID owner = UUID.randomUUID();
            storage.issue(token, "cosmetic:wings", owner);
            DupeStorage.Case found = storage.observe(token, 3, "inventory:Player");
            assertNotNull(found);
            assertEquals(3, found.copies());

            assertTrue(storage.vote(token, UUID.randomUUID(), "keep", 2).accepted());
            DupeStorage.VoteResult result = storage.vote(token, UUID.randomUUID(), "keep", 2);
            assertEquals("keep", result.decision());
            assertEquals(owner.toString(), storage.resolve(token, result.decision()));

            assertEquals(3, storage.token(token).allowedCopies());
            assertEquals(3, storage.token(token).remainingUses());
            assertNotNull(storage.observe(token, 4, "inventory:Player, dropped:world"));
            assertTrue(storage.vote(token, UUID.randomUUID(), "keep", 2).accepted());
            DupeStorage.VoteResult reopenedVote = storage.vote(token, UUID.randomUUID(), "keep", 2);
            assertEquals("keep", reopenedVote.decision());
            assertEquals(owner.toString(), storage.resolve(token, "keep"));
            assertEquals(4, storage.token(token).allowedCopies());
            assertEquals(4, storage.token(token).remainingUses());
            for (int use = 1; use <= 4; use++) {
                assertTrue(storage.consume(token, UUID.randomUUID(), "copy:" + use));
            }
            assertFalse(storage.consume(token, UUID.randomUUID(), "copy:5"));
            assertEquals(TokenStatus.CONSUMED, storage.token(token).status());
        }
    }

    @Test
    void dismissKeepsTokenActiveAndRevocationPreventsConsumption() throws Exception {
        try (DupeStorage storage = openStorage()) {
            String token = "token-3";
            UUID owner = UUID.randomUUID();
            UUID redeemer = UUID.randomUUID();
            storage.issue(token, "registered:gear", owner);
            assertNotNull(storage.observe(token, 2, "chest:world"));
            assertEquals(owner.toString(), storage.resolve(token, "dismiss"));
            assertEquals(TokenStatus.ACTIVE, storage.token(token).status());

            assertNotNull(storage.observe(token, 2, "chest:world"));
            assertEquals(owner.toString(), storage.resolve(token, "revoke"));
            assertEquals(TokenStatus.REVOKED, storage.token(token).status());
            assertFalse(storage.consume(token, redeemer, "use:revoked"));
        }
    }

    @Test
    void punishmentConfirmationRequiresRevocationAndCountsConfirmedCases() throws Exception {
        try (DupeStorage storage = openStorage()) {
            UUID accused = UUID.randomUUID();
            storage.issue("token-4", "registered:test", UUID.randomUUID());
            assertNotNull(storage.observe("token-4", 2, "inventory:Player"));
            assertFalse(storage.confirm("token-4", accused, "Accused", "Admin").confirmed());

            storage.resolve("token-4", "revoke");
            DupeStorage.Confirmation first = storage.confirm("token-4", accused, "Accused", "Admin");
            assertTrue(first.confirmed());
            assertEquals(1, first.infractions());
            assertFalse(storage.confirm("token-4", accused, "Accused", "Admin").confirmed());
            assertEquals(1, storage.infractions(accused));

            storage.issue("token-5", "registered:test", UUID.randomUUID());
            assertNotNull(storage.observe("token-5", 2, "inventory:Player"));
            storage.resolve("token-5", "revoke");
            DupeStorage.Confirmation second = storage.confirm("token-5", accused, "Accused", "OtherAdmin");
            assertTrue(second.confirmed());
            assertEquals(2, second.infractions());
        }
    }

    private DupeStorage openStorage() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.type", "sqlite");
        config.set("database.sqlite-file", "test.db");
        return new DupeStorage(tempDir.toFile(), config);
    }
}
