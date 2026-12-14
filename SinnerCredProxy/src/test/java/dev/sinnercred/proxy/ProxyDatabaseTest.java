package dev.sinnercred.proxy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyDatabaseTest {
    @TempDir
    Path tempDir;

    @Test
    void proxyBalanceChangesAndPaymentsPersistAtomically() throws SQLException {
        ProxyDatabase database = database();
        database.verify();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();

        assertTrue(database.change(sender, ProxyCurrency.CREDITS, ProxyDatabase.Mutation.SET, 10).changed());
        assertTrue(database.change(sender, ProxyCurrency.CREDITS, ProxyDatabase.Mutation.SET, 10).changed());
        assertTrue(database.change(sender, ProxyCurrency.COINS, ProxyDatabase.Mutation.SET, 4).changed());

        ProxyDatabase.TransferResult transfer = database.transfer(sender, recipient, ProxyCurrency.CREDITS, 2.5);
        assertTrue(transfer.transferred());
        assertEquals(7.5, database.balances(sender).credits());
        assertEquals(4.0, database.balances(sender).coins());
        assertEquals(2.5, database.balances(recipient).credits());

        ProxyDatabase.TransferResult insufficient =
            database.transfer(sender, recipient, ProxyCurrency.CREDITS, 20);
        assertFalse(insufficient.transferred());
        assertEquals(7.5, database.balances(sender).credits());
        assertEquals(2.5, database.balances(recipient).credits());
    }

    @Test
    void startupRequiresAnInitializedSinnerCredDatabase() throws SQLException {
        String url = "jdbc:sqlite:" + tempDir.resolve("empty.db");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE sc_meta (meta_key TEXT PRIMARY KEY, meta_value TEXT NOT NULL)");
            statement.executeUpdate("CREATE TABLE sc_balances (player_id TEXT PRIMARY KEY, coins REAL NOT NULL, credits REAL NOT NULL)");
        }
        ProxyDatabase database = new ProxyDatabase(() -> DriverManager.getConnection(url), false);
        assertThrows(SQLException.class, database::verify);
    }

    @Test
    void startupRejectsDatabaseMarkedAsNotInitialized() throws SQLException {
        String url = "jdbc:sqlite:" + tempDir.resolve("not-initialized.db");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE sc_meta (meta_key TEXT PRIMARY KEY, meta_value TEXT NOT NULL)");
            statement.executeUpdate("INSERT INTO sc_meta (meta_key, meta_value) VALUES ('initialized', '0')");
            statement.executeUpdate("CREATE TABLE sc_balances (player_id TEXT PRIMARY KEY, coins REAL NOT NULL, credits REAL NOT NULL)");
        }
        ProxyDatabase database = new ProxyDatabase(() -> DriverManager.getConnection(url), false);
        assertThrows(SQLException.class, database::verify);
    }

    private ProxyDatabase database() throws SQLException {
        String url = "jdbc:sqlite:" + tempDir.resolve("sinnercred.db");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE sc_meta (meta_key TEXT PRIMARY KEY, meta_value TEXT NOT NULL)");
            statement.executeUpdate("INSERT INTO sc_meta (meta_key, meta_value) VALUES ('initialized', '1')");
            statement.executeUpdate("CREATE TABLE sc_balances (player_id TEXT PRIMARY KEY, coins REAL NOT NULL, credits REAL NOT NULL)");
        }
        return new ProxyDatabase(() -> DriverManager.getConnection(url), false);
    }
}
