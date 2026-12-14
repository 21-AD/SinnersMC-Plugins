package dev.sinnercosmetics;

import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

final class CosmeticsStorage implements AutoCloseable {
    private final Connection connection;
    private final boolean mysql;

    CosmeticsStorage(File folder, FileConfiguration config) throws SQLException {
        String type = config.getString("database.type", "sqlite");
        if ("sqlite".equalsIgnoreCase(type)) {
            String name = config.getString("database.sqlite-file", "sinner-cosmetics.db");
            if (name == null || !name.matches("[A-Za-z0-9_.-]+") || name.equals(".") || name.equals("..")) {
                throw new SQLException("database.sqlite-file must be a filename in the plugin directory");
            }
            loadDriver("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + new File(folder, name).getAbsolutePath());
            mysql = false;
        } else if ("mysql".equalsIgnoreCase(type)) {
            String host = config.getString("database.mysql.host", "localhost");
            String database = config.getString("database.mysql.database", "sinner_cosmetics");
            int port = config.getInt("database.mysql.port", 3306);
            String sslMode = config.getString("database.mysql.ssl-mode", "REQUIRED").toUpperCase(Locale.ROOT);
            if (host == null || !host.matches("[A-Za-z0-9.-]+") || database == null
                || !database.matches("[A-Za-z0-9_-]+") || port < 1 || port > 65535
                || !java.util.Set.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY").contains(sslMode)) {
                throw new SQLException("Invalid MySQL host, database name, port, or SSL mode");
            }
            Properties properties = new Properties();
            properties.setProperty("user", config.getString("database.mysql.username", "sinner_cosmetics"));
            properties.setProperty("password", config.getString("database.mysql.password", ""));
            properties.setProperty("connectTimeout", "5000");
            properties.setProperty("socketTimeout", "5000");
            properties.setProperty("sslMode", sslMode);
            loadDriver("com.mysql.cj.jdbc.Driver");
            connection = DriverManager.getConnection("jdbc:mysql://" + host + ":" + port + "/" + database, properties);
            mysql = true;
        } else {
            throw new SQLException("Unsupported database.type: " + type);
        }
        try {
            initializeSchema();
        } catch (SQLException exception) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                exception.addSuppressed(closeFailure);
            }
            throw exception;
        }
    }

    private static void loadDriver(String name) throws SQLException {
        try {
            Class.forName(name, true, CosmeticsStorage.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new SQLException("Database driver is unavailable: " + name, exception);
        }
    }

    private void initializeSchema() throws SQLException {
        String engine = mysql ? " ENGINE=InnoDB" : "";
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cosmetics_owned (owner_id VARCHAR(36) NOT NULL, cosmetic_id VARCHAR(64) NOT NULL, unlocked_at BIGINT NOT NULL, PRIMARY KEY (owner_id, cosmetic_id))" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cosmetics_equipped (owner_id VARCHAR(36) NOT NULL, slot VARCHAR(16) NOT NULL, cosmetic_id VARCHAR(64) NOT NULL, PRIMARY KEY (owner_id, slot))" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS cosmetics_redemptions (id VARCHAR(36) PRIMARY KEY, token_id VARCHAR(36) NOT NULL, owner_id VARCHAR(36) NOT NULL, cosmetic_id VARCHAR(64) NOT NULL, redeemed_at BIGINT NOT NULL)" + engine);
        }
    }

    synchronized boolean isOwned(UUID player, String cosmeticId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT 1 FROM cosmetics_owned WHERE owner_id = ? AND cosmetic_id = ?")) {
            statement.setString(1, player.toString());
            statement.setString(2, cosmeticId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    synchronized void redeem(UUID player, String cosmeticId, String tokenId) throws SQLException {
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO cosmetics_redemptions (id, token_id, owner_id, cosmetic_id, redeemed_at) VALUES (?, ?, ?, ?, ?)")) {
                statement.setString(1, UUID.randomUUID().toString());
                statement.setString(2, tokenId);
                statement.setString(3, player.toString());
                statement.setString(4, cosmeticId);
                statement.setLong(5, System.currentTimeMillis());
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO cosmetics_owned (owner_id, cosmetic_id, unlocked_at) VALUES (?, ?, ?)")) {
                statement.setString(1, player.toString());
                statement.setString(2, cosmeticId);
                statement.setLong(3, System.currentTimeMillis());
                statement.executeUpdate();
            } catch (SQLException exception) {
                if (!isConstraintViolation(exception)) {
                    throw exception;
                }
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized boolean trade(UUID player, String cosmeticId) throws SQLException {
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM cosmetics_owned WHERE owner_id = ? AND cosmetic_id = ?")) {
                statement.setString(1, player.toString());
                statement.setString(2, cosmeticId);
                if (statement.executeUpdate() != 1) {
                    connection.rollback();
                    return false;
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM cosmetics_equipped WHERE owner_id = ? AND cosmetic_id = ?")) {
                statement.setString(1, player.toString());
                statement.setString(2, cosmeticId);
                statement.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized void restoreOwnership(UUID player, String cosmeticId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO cosmetics_owned (owner_id, cosmetic_id, unlocked_at) VALUES (?, ?, ?)")) {
            statement.setString(1, player.toString());
            statement.setString(2, cosmeticId);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (!isConstraintViolation(exception)) {
                throw exception;
            }
        }
    }

    synchronized void equip(UUID player, CosmeticDefinition.Slot slot, String cosmeticId) throws SQLException {
        connection.setAutoCommit(false);
        try {
            if (!isOwned(player, cosmeticId)) {
                throw new SQLException("Player does not own cosmetic " + cosmeticId);
            }
            try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM cosmetics_equipped WHERE owner_id = ? AND slot = ?")) {
                delete.setString(1, player.toString());
                delete.setString(2, slot.name());
                delete.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO cosmetics_equipped (owner_id, slot, cosmetic_id) VALUES (?, ?, ?)")) {
                insert.setString(1, player.toString());
                insert.setString(2, slot.name());
                insert.setString(3, cosmeticId);
                insert.executeUpdate();
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized void clearEquipped(UUID player, CosmeticDefinition.Slot slot) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM cosmetics_equipped WHERE owner_id = ? AND slot = ?")) {
            statement.setString(1, player.toString());
            statement.setString(2, slot.name());
            statement.executeUpdate();
        }
    }

    synchronized String equipped(UUID player, CosmeticDefinition.Slot slot) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT cosmetic_id FROM cosmetics_equipped WHERE owner_id = ? AND slot = ?")) {
            statement.setString(1, player.toString());
            statement.setString(2, slot.name());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    private static boolean isConstraintViolation(SQLException exception) {
        return exception.getSQLState() != null && exception.getSQLState().startsWith("23");
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
