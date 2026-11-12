package dev.sinnercred;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TokenDatabaseTest {
    @TempDir Path directory;

    @Test
    void persistsTokenAndBalancesAcrossReopen() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var token = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 12.5, "",
            1, 0, "ACTIVE", "withdraw", "Holder", "world (1, 2, 3)", "Seen", "", 4);
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            assertFalse(db.initialized());
            db.save(Map.of(owner, 3.0), Map.of(owner, 5.0), Map.of(id, token));
            assertTrue(db.initialized());
        }
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            Map<UUID, Double> coins = new HashMap<>();
            Map<UUID, Double> credits = new HashMap<>();
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            db.load(coins, credits, tokens);
            assertEquals(3.0, coins.get(owner));
            assertEquals(5.0, credits.get(owner));
            assertEquals(owner, tokens.get(id).ownerId());
            assertEquals("world (1, 2, 3)", tokens.get(id).lastKnownLocation());
            assertEquals(12.5, tokens.get(id).amount());
        }
    }

    @Test
    void rejectsUnknownDatabaseTypeAndUnsafeFileName() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.type", "invalid");
        assertThrows(java.sql.SQLException.class, () -> TokenDatabase.open(directory.toFile(), config));
        config.set("database.type", "sqlite");
        config.set("database.sqlite-file", "../outside.db");
        assertThrows(java.sql.SQLException.class, () -> TokenDatabase.open(directory.toFile(), config));
    }

    @Test
    void preventsTwoServersFromOpeningTheSameSqliteDatabase() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        try (TokenDatabase first = TokenDatabase.open(directory.toFile(), config)) {
            assertThrows(java.sql.SQLException.class, () -> TokenDatabase.open(directory.toFile(), config));
        }

        try (TokenDatabase reopened = TokenDatabase.open(directory.toFile(), config)) {
            assertFalse(reopened.initialized());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SINNERCRED_TEST_MYSQL_PORT", matches = "[0-9]+")
    void mysqlStoresTransactionsCasesAndEnforcesSingleServerLock() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.type", "mysql");
        config.set("database.mysql.host", "127.0.0.1");
        config.set("database.mysql.port", Integer.parseInt(System.getenv("SINNERCRED_TEST_MYSQL_PORT")));
        config.set("database.mysql.database", "sinnercred_test");
        config.set("database.mysql.username", "root");
        config.set("database.mysql.password", System.getenv("SINNERCRED_TEST_MYSQL_PASSWORD"));
        config.set("database.mysql.ssl-mode", "DISABLED");
        UUID player = UUID.randomUUID();
        String token = UUID.randomUUID().toString();
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), config)) {
            Map<UUID, Double> coins = new HashMap<>();
            Map<UUID, Double> credits = new HashMap<>();
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            if (db.initialized()) {
                db.load(coins, credits, tokens);
            }
            coins.put(player, 1.0);
            credits.put(player, 2.0);
            tokens.put(token, new SinnerCredPlugin.CreditTokenRecord(token, player, "Player", 5, "",
                1, 0, "ACTIVE", "withdraw", "Player", "world", "Created", "", 1));
            db.save(coins, credits, tokens);
            assertThrows(java.sql.SQLException.class, () -> TokenDatabase.open(directory.toFile(), config));
            DuplicateCaseStore cases = new DuplicateCaseStore(db.connection());
            var incident = cases.observe(UUID.randomUUID().toString(), "two copies", 1);
            var confirmation = cases.confirm(incident.id(), player, "Player", "Admin", true, 1, 100, 1);
            assertEquals(1, confirmation.infractions());
            assertEquals(DuplicateCaseStore.VoteResult.ACCUSED, cases.vote(confirmation.voteId(), player, "ban", 1));
            assertEquals(DuplicateCaseStore.VoteResult.ACCEPTED, cases.vote(confirmation.voteId(), UUID.randomUUID(), "keep", 1));
            assertEquals(1, cases.tally(confirmation.voteId()).keep());
            assertEquals("OPEN", cases.confirmedCases(player).getFirst().voteStatus());
            var dismissed = cases.observe(UUID.randomUUID().toString(), "other copy", 2);
            assertEquals(1, cases.unconfirmedCases(1).size());
            assertTrue(cases.dismiss(dismissed.id(), "Admin"));
            assertTrue(cases.unconfirmedCases(1).isEmpty());
        }
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), config)) {
            Map<UUID, Double> coins = new HashMap<>();
            Map<UUID, Double> credits = new HashMap<>();
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            db.load(coins, credits, tokens);
            assertEquals(2.0, credits.get(player));
            assertEquals(player, tokens.get(token).ownerId());
            assertEquals("Created", db.history(token).getFirst().event());
            assertEquals(1, new DuplicateCaseStore(db.connection()).infractions(player));
        }
    }

    @Test
    void failedTokenWriteRollsBackBalanceAndCanBeRetried() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var good = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 5, "",
            1, 0, "ACTIVE", "withdraw", "Owner", "world", "Created", "", 1);
        var bad = new SinnerCredPlugin.CreditTokenRecord(id, owner, null, 5, "",
            1, 0, "REDEEMED", "withdraw", "Owner", "world", "Redeemed", "", 2);
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            db.save(Map.of(), Map.of(owner, 5.0), Map.of(id, good));
            assertThrows(java.sql.SQLException.class,
                () -> db.save(Map.of(), Map.of(owner, 10.0), Map.of(id, bad)));
        }
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            Map<UUID, Double> coins = new HashMap<>();
            Map<UUID, Double> credits = new HashMap<>();
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            db.load(coins, credits, tokens);
            assertEquals(5.0, credits.get(owner));
            assertEquals("ACTIVE", tokens.get(id).status());
            db.save(coins, Map.of(owner, 7.0), tokens);
        }
    }

    @Test
    void refusesToLoadCorruptTokenAmounts() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var token = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 5, "",
            1, 0, "ACTIVE", "withdraw", "Owner", "world", "Created", "", 1);
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            db.save(Map.of(), Map.of(), Map.of(id, token));
            try (var statement = db.connection().createStatement()) {
                statement.executeUpdate("UPDATE sc_tokens SET amount = -1");
            }
        }
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            assertThrows(java.sql.SQLException.class, () -> db.load(new HashMap<>(), new HashMap<>(), new HashMap<>()));
        }
    }
}
