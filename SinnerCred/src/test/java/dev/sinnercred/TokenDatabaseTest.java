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
    void reloadReplacesStaleCachedBalancesAndTokenRecords() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stalePlayer = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var token = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 12.5, "",
            1, 0, "ACTIVE", "withdraw", "Holder", "world", "Created", "", 4);
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            db.save(Map.of(owner, 3.0), Map.of(owner, 5.0), Map.of(id, token));
            Map<UUID, Double> coins = new HashMap<>(Map.of(stalePlayer, 9.0));
            Map<UUID, Double> credits = new HashMap<>(Map.of(stalePlayer, 8.0));
            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            tokens.put("stale-token", token);

            db.load(coins, credits, tokens);
            assertFalse(coins.containsKey(stalePlayer));
            assertFalse(credits.containsKey(stalePlayer));
            assertFalse(tokens.containsKey("stale-token"));
            assertEquals(3.0, db.balance(owner, false));

            try (var update = db.connection().prepareStatement("UPDATE sc_balances SET coins = ? WHERE player_id = ?")) {
                update.setDouble(1, 7.0);
                update.setString(2, owner.toString());
                update.executeUpdate();
            }
            assertEquals(7.0, db.balance(owner, false));
            db.load(coins, credits, tokens);
            assertEquals(7.0, coins.get(owner));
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
    void mysqlStoresTransactionsAndAllowsConcurrentServerConnections() throws Exception {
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
            try (TokenDatabase secondServer = TokenDatabase.open(directory.toFile(), config)) {
                secondServer.withExclusiveState(() -> {
                    Map<UUID, Double> secondCoins = new HashMap<>();
                    Map<UUID, Double> secondCredits = new HashMap<>();
                    Map<String, SinnerCredPlugin.CreditTokenRecord> secondTokens = new HashMap<>();
                    secondServer.load(secondCoins, secondCredits, secondTokens);
                    secondCoins.merge(player, 2.0, Double::sum);
                    secondServer.save(secondCoins, secondCredits, secondTokens);
                    return null;
                });
                db.withExclusiveState(() -> {
                    Map<UUID, Double> refreshedCoins = new HashMap<>();
                    Map<UUID, Double> refreshedCredits = new HashMap<>();
                    Map<String, SinnerCredPlugin.CreditTokenRecord> refreshedTokens = new HashMap<>();
                    db.load(refreshedCoins, refreshedCredits, refreshedTokens);
                    assertEquals(3.0, refreshedCoins.get(player));
                    return null;
                });
            }
            DuplicateCaseStore cases = new DuplicateCaseStore(db.connection());
            var incident = cases.observe(token, "two copies", 1);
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

    @Test
    void settlesKeepVoteAndAdjustedTokenAmountAtomically() throws Exception {
        UUID owner = UUID.randomUUID();
        String id = UUID.randomUUID().toString();
        var original = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 5, "",
            1, 0, "ACTIVE", "withdraw", "Owner", "world", "Created", "", 1);
        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            db.save(Map.of(), Map.of(), Map.of(id, original));
            DuplicateCaseStore cases = new DuplicateCaseStore(db.connection());
            var incident = cases.observe(id, "three copies", 2, 3);
            String voteId = cases.confirm(incident.id(), owner, "Owner", "Admin", true, 1, 100, 1).voteId();
            var updated = new SinnerCredPlugin.CreditTokenRecord(id, owner, "Owner", 15, "",
                1, 0, "ACTIVE", "withdraw", "Owner", "world", "Community vote kept 3 copies", "", 3);

            db.settleKeepVote(voteId, updated);
            assertEquals("KEEP", cases.confirmedCases(owner).getFirst().voteStatus());
            assertThrows(java.sql.SQLException.class, () -> db.settleKeepVote(voteId, updated));

            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens = new HashMap<>();
            db.load(new HashMap<>(), new HashMap<>(), tokens);
            assertEquals(15, tokens.get(id).amount());
            assertEquals("Community vote kept 3 copies", db.history(id).getFirst().event());
        }
    }

    @Test
    void upgradesExistingCaseTableWithCopyCount() throws Exception {
        Path databaseFile = directory.resolve("sinnercred.db");
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + databaseFile);
             var statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE sc_cases (id VARCHAR(36) PRIMARY KEY, token_id VARCHAR(36) NOT NULL, "
                + "detected_at BIGINT NOT NULL, details VARCHAR(4000) NOT NULL, active INTEGER NOT NULL, "
                + "accused_id VARCHAR(36) NOT NULL, accused_name VARCHAR(255) NOT NULL, confirmed_by VARCHAR(255) NOT NULL)");
        }

        try (TokenDatabase db = TokenDatabase.open(directory.toFile(), new YamlConfiguration())) {
            var incident = new DuplicateCaseStore(db.connection()).observe("token", "four copies", 1, 4);
            assertEquals(4, new DuplicateCaseStore(db.connection()).unconfirmedCases(1).getFirst().copies());
            assertEquals("token", incident.token());
            try (var columns = db.connection().getMetaData().getColumns(db.connection().getCatalog(), null, "sc_cases", null)) {
                java.util.Set<String> names = new java.util.HashSet<>();
                while (columns.next()) {
                    names.add(columns.getString("COLUMN_NAME").toLowerCase(java.util.Locale.ROOT));
                }
                assertTrue(names.contains("copy_count"));
                assertTrue(names.contains("last_observed_at"));
            }
        }
    }
}
