package dev.sinnerdupeguard;

import dev.sinnerdupeguard.api.TokenInfo;
import dev.sinnerdupeguard.api.TokenStatus;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

final class DupeStorage implements AutoCloseable {
    record Case(String tokenId, String itemType, UUID ownerId, int copies, String details, long detectedAt) {
    }

    record VoteResult(boolean accepted, String decision, int keepVotes, int revokeVotes) {
    }

    record Confirmation(boolean confirmed, int infractions) {
    }

    private final Connection connection;
    private final boolean mysql;

    DupeStorage(File folder, FileConfiguration config) throws SQLException {
        String type = config.getString("database.type", "sqlite");
        if ("sqlite".equalsIgnoreCase(type)) {
            String name = config.getString("database.sqlite-file", "sinner-antidupe.db");
            if (name == null || !name.matches("[A-Za-z0-9_.-]+") || name.equals(".") || name.equals("..")) {
                throw new SQLException("database.sqlite-file must be a filename in the plugin directory");
            }
            loadDriver("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + new File(folder, name).getAbsolutePath());
            mysql = false;
        } else if ("mysql".equalsIgnoreCase(type)) {
            String host = config.getString("database.mysql.host", "localhost");
            String database = config.getString("database.mysql.database", "sinner_antidupe");
            int port = config.getInt("database.mysql.port", 3306);
            String sslMode = config.getString("database.mysql.ssl-mode", "REQUIRED").toUpperCase(Locale.ROOT);
            if (host == null || !host.matches("[A-Za-z0-9.-]+") || database == null
                || !database.matches("[A-Za-z0-9_-]+") || port < 1 || port > 65535
                || !java.util.Set.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY").contains(sslMode)) {
                throw new SQLException("Invalid MySQL host, database name, port, or SSL mode");
            }
            Properties properties = new Properties();
            properties.setProperty("user", config.getString("database.mysql.username", "sinner_antidupe"));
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
            Class.forName(name, true, DupeStorage.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new SQLException("Database driver is unavailable: " + name, exception);
        }
    }

    private void initializeSchema() throws SQLException {
        String engine = mysql ? " ENGINE=InnoDB" : "";
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sd_items (token_id VARCHAR(36) PRIMARY KEY, item_type VARCHAR(128) NOT NULL, owner_id VARCHAR(36) NOT NULL, status VARCHAR(16) NOT NULL, allowed_copies INTEGER NOT NULL, remaining_uses INTEGER NOT NULL, observed_copies INTEGER NOT NULL DEFAULT 0, redeemer_id VARCHAR(36) NOT NULL DEFAULT '', issued_at BIGINT NOT NULL, last_seen BIGINT NOT NULL DEFAULT 0)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sd_cases (token_id VARCHAR(36) PRIMARY KEY, item_type VARCHAR(128) NOT NULL, owner_id VARCHAR(36) NOT NULL, copies INTEGER NOT NULL, details VARCHAR(1000) NOT NULL, detected_at BIGINT NOT NULL, status VARCHAR(16) NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sd_votes (token_id VARCHAR(36) NOT NULL, voter_id VARCHAR(36) NOT NULL, choice VARCHAR(16) NOT NULL, voted_at BIGINT NOT NULL, PRIMARY KEY (token_id, voter_id))" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sd_consumptions (token_id VARCHAR(36) NOT NULL, operation_id VARCHAR(160) NOT NULL, redeemer_id VARCHAR(36) NOT NULL, consumed_at BIGINT NOT NULL, PRIMARY KEY (token_id, operation_id))" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sd_confirmations (token_id VARCHAR(36) PRIMARY KEY, accused_id VARCHAR(36) NOT NULL, accused_name VARCHAR(255) NOT NULL, confirmed_by VARCHAR(255) NOT NULL, confirmed_at BIGINT NOT NULL)" + engine);
        }
    }

    synchronized void issue(String token, String itemType, UUID ownerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sd_items (token_id, item_type, owner_id, status, allowed_copies, remaining_uses, observed_copies, issued_at) VALUES (?, ?, ?, 'ACTIVE', 1, 1, 0, ?)")) {
            statement.setString(1, token);
            statement.setString(2, itemType);
            statement.setString(3, ownerId == null ? "" : ownerId.toString());
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    synchronized TokenInfo token(String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT token_id, item_type, owner_id, status, allowed_copies, remaining_uses, observed_copies, redeemer_id FROM sd_items WHERE token_id = ?")) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? readToken(result) : null;
            }
        }
    }

    synchronized boolean consume(String id, UUID redeemer, String operationId) throws SQLException {
        if (operationId == null || !operationId.matches("[A-Za-z0-9_.:-]{1,160}")) {
            throw new IllegalArgumentException("operationId must contain 1-160 letters, digits, or . _ : -");
        }
        String previousRedeemer = consumptionRedeemer(id, operationId);
        if (previousRedeemer != null) {
            return previousRedeemer.equals(redeemer.toString());
        }
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sd_items SET status = CASE WHEN remaining_uses <= 1 THEN 'CONSUMED' ELSE 'ACTIVE' END, remaining_uses = remaining_uses - 1, redeemer_id = ? WHERE token_id = ? AND status = 'ACTIVE' AND remaining_uses > 0")) {
                statement.setString(1, redeemer.toString());
                statement.setString(2, id);
                if (statement.executeUpdate() != 1) {
                    connection.rollback();
                    return false;
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO sd_consumptions (token_id, operation_id, redeemer_id, consumed_at) VALUES (?, ?, ?, ?)")) {
                statement.setString(1, id);
                statement.setString(2, operationId);
                statement.setString(3, redeemer.toString());
                statement.setLong(4, System.currentTimeMillis());
                statement.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException exception) {
            connection.rollback();
            if (isConstraintViolation(exception)) {
                String savedRedeemer = consumptionRedeemer(id, operationId);
                if (redeemer.toString().equals(savedRedeemer)) {
                    return true;
                }
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private String consumptionRedeemer(String id, String operationId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT redeemer_id FROM sd_consumptions WHERE token_id = ? AND operation_id = ?")) {
            statement.setString(1, id);
            statement.setString(2, operationId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    synchronized Case observe(String id, int copies, String details) throws SQLException {
        TokenInfo item = token(id);
        if (item == null || item.status() != TokenStatus.ACTIVE) {
            return null;
        }
        long now = System.currentTimeMillis();
        String safeDetails = details.length() <= 1000 ? details : details.substring(0, 997) + "...";
        try (PreparedStatement statement = connection.prepareStatement(
            "UPDATE sd_items SET observed_copies = ?, last_seen = ? WHERE token_id = ?")) {
            statement.setInt(1, copies);
            statement.setLong(2, now);
            statement.setString(3, id);
            statement.executeUpdate();
        }
        item = token(id);
        if (item == null || item.status() != TokenStatus.ACTIVE) {
            return null;
        }
        if (copies <= item.allowedCopies()) {
            return null;
        }
        Case existing = openCase(id);
        if (existing != null) {
            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sd_cases SET copies = CASE WHEN copies < ? THEN ? ELSE copies END, details = ? WHERE token_id = ? AND status = 'OPEN'")) {
                statement.setInt(1, copies);
                statement.setInt(2, copies);
                statement.setString(3, safeDetails);
                statement.setString(4, id);
                statement.executeUpdate();
            }
            return null;
        }
        String previousStatus = caseStatus(id);
        if (previousStatus != null) {
            connection.setAutoCommit(false);
            try {
                int reopened;
                try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE sd_cases SET copies = ?, details = ?, detected_at = ?, status = 'OPEN' WHERE token_id = ? AND status <> 'OPEN'")) {
                    statement.setInt(1, copies);
                    statement.setString(2, safeDetails);
                    statement.setLong(3, now);
                    statement.setString(4, id);
                    reopened = statement.executeUpdate();
                }
                if (reopened == 1) {
                    try (PreparedStatement statement = connection.prepareStatement("DELETE FROM sd_votes WHERE token_id = ?")) {
                        statement.setString(1, id);
                        statement.executeUpdate();
                    }
                    connection.commit();
                    return new Case(id, item.itemType(), item.ownerId(), copies, safeDetails, now);
                }
                connection.rollback();
                return null;
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sd_cases (token_id, item_type, owner_id, copies, details, detected_at, status) VALUES (?, ?, ?, ?, ?, ?, 'OPEN')")) {
            statement.setString(1, id);
            statement.setString(2, item.itemType());
            statement.setString(3, item.ownerId() == null ? "" : item.ownerId().toString());
            statement.setInt(4, copies);
            statement.setString(5, safeDetails);
            statement.setLong(6, now);
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (!isConstraintViolation(exception)) {
                throw exception;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sd_cases SET copies = CASE WHEN copies < ? THEN ? ELSE copies END, details = ? WHERE token_id = ? AND status = 'OPEN'")) {
                statement.setInt(1, copies);
                statement.setInt(2, copies);
                statement.setString(3, safeDetails);
                statement.setString(4, id);
                statement.executeUpdate();
            }
            return null;
        }
        return new Case(id, item.itemType(), item.ownerId(), copies, safeDetails, now);
    }

    private String caseStatus(String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT status FROM sd_cases WHERE token_id = ?")) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    private static boolean isConstraintViolation(SQLException exception) {
        return exception.getErrorCode() == 19
            || exception.getSQLState() != null && exception.getSQLState().startsWith("23");
    }

    synchronized List<Case> openCases() throws SQLException {
        List<Case> cases = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT token_id, item_type, owner_id, copies, details, detected_at FROM sd_cases WHERE status = 'OPEN' ORDER BY detected_at DESC");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                cases.add(readCase(result));
            }
        }
        return cases;
    }

    synchronized Case openCase(String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT token_id, item_type, owner_id, copies, details, detected_at FROM sd_cases WHERE token_id = ? AND status = 'OPEN'")) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? readCase(result) : null;
            }
        }
    }

    synchronized String resolve(String id, String decision) throws SQLException {
        String caseStatus = switch (decision) {
            case "keep" -> "KEPT";
            case "revoke" -> "REVOKED";
            case "dismiss" -> "DISMISSED";
            default -> throw new SQLException("Unknown case decision: " + decision);
        };
        connection.setAutoCommit(false);
        try {
            Case found = openCase(id);
            if (found == null) {
                connection.rollback();
                return null;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sd_cases SET status = ? WHERE token_id = ? AND status = 'OPEN'")) {
                statement.setString(1, caseStatus);
                statement.setString(2, id);
                if (statement.executeUpdate() != 1) {
                    connection.rollback();
                    return null;
                }
            }
            if ("keep".equals(decision)) {
                TokenInfo current = token(id);
                if (current == null || current.status() != TokenStatus.ACTIVE) {
                    throw new SQLException("Item token is no longer active");
                }
                int addedUses = Math.max(0, found.copies() - current.allowedCopies());
                try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE sd_items SET allowed_copies = ?, remaining_uses = remaining_uses + ? WHERE token_id = ? AND status = 'ACTIVE'")) {
                    statement.setInt(1, found.copies());
                    statement.setInt(2, addedUses);
                    statement.setString(3, id);
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("Item token is no longer active");
                    }
                }
            } else if ("revoke".equals(decision)) {
                try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE sd_items SET status = 'REVOKED', remaining_uses = 0 WHERE token_id = ? AND status = 'ACTIVE'")) {
                    statement.setString(1, id);
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("Item token is no longer active");
                    }
                }
            } else if (!"dismiss".equals(decision)) {
                throw new SQLException("Unknown case decision: " + decision);
            }
            connection.commit();
            return found.ownerId() == null ? "" : found.ownerId().toString();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized VoteResult vote(String id, UUID voter, String choice, int threshold) throws SQLException {
        if (openCase(id) == null) {
            return new VoteResult(false, null, 0, 0);
        }
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sd_votes (token_id, voter_id, choice, voted_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, id);
            statement.setString(2, voter.toString());
            statement.setString(3, choice);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException exception) {
            if (isConstraintViolation(exception)) {
                return new VoteResult(false, null, 0, 0);
            }
            throw exception;
        }
        int keep;
        int revoke;
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT choice, COUNT(*) FROM sd_votes WHERE token_id = ? GROUP BY choice")) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                keep = 0;
                revoke = 0;
                while (result.next()) {
                    if ("keep".equals(result.getString(1))) {
                        keep = result.getInt(2);
                    } else if ("revoke".equals(result.getString(1))) {
                        revoke = result.getInt(2);
                    }
                }
            }
        }
        String decision = keep >= threshold ? "keep" : revoke >= threshold ? "revoke" : null;
        return new VoteResult(true, decision, keep, revoke);
    }

    synchronized Confirmation confirm(String token, UUID accusedId, String accusedName, String admin) throws SQLException {
        connection.setAutoCommit(false);
        try {
            if (!"REVOKED".equals(caseStatus(token))) {
                connection.rollback();
                return new Confirmation(false, 0);
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO sd_confirmations (token_id, accused_id, accused_name, confirmed_by, confirmed_at) VALUES (?, ?, ?, ?, ?)")) {
                statement.setString(1, token);
                statement.setString(2, accusedId.toString());
                statement.setString(3, accusedName);
                statement.setString(4, admin);
                statement.setLong(5, System.currentTimeMillis());
                statement.executeUpdate();
            }
            int count;
            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM sd_confirmations WHERE accused_id = ?")) {
                statement.setString(1, accusedId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    result.next();
                    count = result.getInt(1);
                }
            }
            connection.commit();
            return new Confirmation(true, count);
        } catch (SQLException exception) {
            connection.rollback();
            if (isConstraintViolation(exception)) {
                return new Confirmation(false, 0);
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized int infractions(UUID player) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT COUNT(*) FROM sd_confirmations WHERE accused_id = ?")) {
            statement.setString(1, player.toString());
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private static TokenInfo readToken(ResultSet result) throws SQLException {
        String owner = result.getString(3);
        String redeemer = result.getString(8);
        return new TokenInfo(result.getString(1), result.getString(2),
            owner.isEmpty() ? null : UUID.fromString(owner),
            TokenStatus.valueOf(result.getString(4)), result.getInt(5), result.getInt(6),
            result.getInt(7), redeemer.isEmpty() ? null : UUID.fromString(redeemer));
    }

    private static Case readCase(ResultSet result) throws SQLException {
        String owner = result.getString(3);
        return new Case(result.getString(1), result.getString(2),
            owner.isEmpty() ? null : UUID.fromString(owner),
            result.getInt(4), result.getString(5), result.getLong(6));
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
