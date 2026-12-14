package dev.sinnercred;

import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

final class TokenDatabase implements AutoCloseable {
    @FunctionalInterface
    interface SqlOperation<T> {
        T run() throws SQLException;
    }

    private final Connection connection;
    private final FileChannel lockChannel;
    private final FileLock fileLock;
    private final boolean mysql;
    private final ReentrantLock operationLock = new ReentrantLock(true);
    private Map<UUID, Double> savedCoins = Map.of();
    private Map<UUID, Double> savedCredits = Map.of();
    private Map<String, SinnerCredPlugin.CreditTokenRecord> savedTokens = Map.of();

    static TokenDatabase open(File folder, FileConfiguration config) throws SQLException {
        String type = config.getString("database.type", "sqlite");
        if ("sqlite".equalsIgnoreCase(type)) {
            String name = config.getString("database.sqlite-file", "sinnercred.db");
            if (name == null || !name.matches("[A-Za-z0-9_.-]+") || name.equals(".") || name.equals("..")) {
                throw new SQLException("database.sqlite-file must be a filename in the plugin directory");
            }
            loadDriver("org.sqlite.JDBC");
            FileChannel channel = null;
            FileLock lock = null;
            try {
                channel = FileChannel.open(new File(folder, name + ".lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                lock = channel.tryLock();
                if (lock == null) {
                    throw new SQLException("The SQLite database is already in use by another SinnerCred server");
                }
                Connection connection = DriverManager.getConnection("jdbc:sqlite:" + new File(folder, name).getAbsolutePath());
                return create(connection, channel, lock);
            } catch (IOException | OverlappingFileLockException exception) {
                closeLock(channel, lock, exception);
                throw new SQLException("Cannot lock the SQLite database", exception);
            } catch (SQLException exception) {
                closeLock(channel, lock, exception);
                throw exception;
            }
        }
        if ("mysql".equalsIgnoreCase(type)) {
            String host = config.getString("database.mysql.host", "localhost");
            String name = config.getString("database.mysql.database", "sinnercred");
            int port = config.getInt("database.mysql.port", 3306);
            String sslMode = config.getString("database.mysql.ssl-mode", "REQUIRED").toUpperCase(java.util.Locale.ROOT);
            if (host == null || !host.matches("[A-Za-z0-9.-]+") || name == null
                || !name.matches("[A-Za-z0-9_-]+") || port < 1 || port > 65535
                || !java.util.Set.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY").contains(sslMode)) {
                throw new SQLException("Invalid MySQL host, database name, or port");
            }
            Properties properties = new Properties();
            properties.setProperty("user", config.getString("database.mysql.username", "sinnercred"));
            properties.setProperty("password", config.getString("database.mysql.password", ""));
            properties.setProperty("connectTimeout", "5000");
            properties.setProperty("socketTimeout", "5000");
            properties.setProperty("sslMode", sslMode);
            loadDriver("com.mysql.cj.jdbc.Driver");
            return create(DriverManager.getConnection("jdbc:mysql://" + host + ":" + port + "/" + name, properties), null, null);
        }
        throw new SQLException("Unsupported database.type: " + type);
    }

    private static void loadDriver(String name) throws SQLException {
        try {
            Class.forName(name, true, TokenDatabase.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new SQLException("Database driver is unavailable: " + name, exception);
        }
    }

    private static void closeLock(FileChannel channel, FileLock lock, Exception cause) {
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
            if (channel != null && channel.isOpen()) {
                channel.close();
            }
        } catch (IOException exception) {
            cause.addSuppressed(exception);
        }
    }

    private static TokenDatabase create(Connection connection, FileChannel channel, FileLock lock) throws SQLException {
        try {
            return new TokenDatabase(connection, channel, lock);
        } catch (SQLException exception) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                exception.addSuppressed(closeFailure);
            }
            throw exception;
        }
    }

    private TokenDatabase(Connection connection, FileChannel lockChannel, FileLock fileLock) throws SQLException {
        this.connection = connection;
        this.lockChannel = lockChannel;
        this.fileLock = fileLock;
        this.mysql = !connection.getMetaData().getDatabaseProductName().equalsIgnoreCase("SQLite");
        withExclusiveState(() -> {
            initializeSchema();
            return null;
        });
    }

    private void initializeSchema() throws SQLException {
        boolean sqlite = !mysql;
        String engine = sqlite ? "" : " ENGINE=InnoDB";
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_meta (meta_key VARCHAR(64) PRIMARY KEY, meta_value VARCHAR(255) NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_balances (player_id VARCHAR(36) PRIMARY KEY, coins DOUBLE NOT NULL, credits DOUBLE NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_tokens (token_id VARCHAR(36) PRIMARY KEY, owner_id VARCHAR(36) NOT NULL, owner_name VARCHAR(255) NOT NULL, amount DOUBLE NOT NULL, redeemer VARCHAR(255) NOT NULL, created_at BIGINT NOT NULL, redeemed_at BIGINT NOT NULL, status VARCHAR(32) NOT NULL, source VARCHAR(255) NOT NULL, holder VARCHAR(255) NOT NULL, location VARCHAR(1000) NOT NULL, last_event VARCHAR(1000) NOT NULL, destruction VARCHAR(255) NOT NULL, last_seen BIGINT NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_history (id VARCHAR(36) PRIMARY KEY, token_id VARCHAR(36) NOT NULL, seen_at BIGINT NOT NULL, holder VARCHAR(255) NOT NULL, location VARCHAR(1000) NOT NULL, event_text VARCHAR(1000) NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_cases (id VARCHAR(36) PRIMARY KEY, token_id VARCHAR(36) NOT NULL, detected_at BIGINT NOT NULL, details VARCHAR(4000) NOT NULL, active INTEGER NOT NULL, accused_id VARCHAR(36) NOT NULL, accused_name VARCHAR(255) NOT NULL, confirmed_by VARCHAR(255) NOT NULL, copy_count INTEGER NOT NULL DEFAULT 1, last_observed_at BIGINT NOT NULL DEFAULT 0)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_votes (id VARCHAR(36) PRIMARY KEY, case_id VARCHAR(36) NOT NULL, accused_id VARCHAR(36) NOT NULL, accused_name VARCHAR(255) NOT NULL, ends_at BIGINT NOT NULL, minimum_votes INTEGER NOT NULL, status VARCHAR(32) NOT NULL)" + engine);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS sc_ballots (vote_id VARCHAR(36) NOT NULL, voter_id VARCHAR(36) NOT NULL, choice VARCHAR(8) NOT NULL, PRIMARY KEY (vote_id, voter_id))" + engine);
        }
        if (!columnExists(connection, "sc_cases", "copy_count")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE sc_cases ADD COLUMN copy_count INTEGER NOT NULL DEFAULT 1");
            }
        }
        if (!columnExists(connection, "sc_cases", "last_observed_at")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE sc_cases ADD COLUMN last_observed_at BIGINT NOT NULL DEFAULT 0");
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE sc_cases SET last_observed_at = detected_at WHERE last_observed_at = 0");
        }
        if (!sqlite) {
            try (PreparedStatement query = connection.prepareStatement("SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('sc_meta', 'sc_balances', 'sc_tokens', 'sc_history', 'sc_cases', 'sc_votes', 'sc_ballots')");
                 ResultSet tables = query.executeQuery()) {
                int count = 0;
                while (tables.next()) {
                    if (!"InnoDB".equalsIgnoreCase(tables.getString(2))) {
                        throw new SQLException("Database table " + tables.getString(1) + " must use InnoDB transactions");
                    }
                    count++;
                }
                if (count != 7) {
                    throw new SQLException("Could not verify all SinnerCred database table engines");
                }
            }
        }

        boolean historyIndex = false;
        try (ResultSet indexes = connection.getMetaData().getIndexInfo(connection.getCatalog(), null, "sc_history", false, false)) {
            while (indexes.next()) {
                if ("sc_history_token_seen".equalsIgnoreCase(indexes.getString("INDEX_NAME"))) {
                    historyIndex = true;
                }
            }
        }
        if (!historyIndex) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("CREATE INDEX sc_history_token_seen ON sc_history (token_id, seen_at)");
            }
        }
    }

    <T> T withExclusiveState(SqlOperation<T> operation) throws SQLException {
        int depth = operationLock.getHoldCount();
        operationLock.lock();
        boolean outermost = depth == 0;
        boolean sharedLockAcquired = false;
        Throwable failure = null;
        T result = null;
        try {
            if (outermost && mysql) {
                acquireSharedLock();
                sharedLockAcquired = true;
            }
            result = operation.run();
        } catch (SQLException | RuntimeException | Error exception) {
            failure = exception;
        } finally {
            SQLException releaseFailure = null;
            if (outermost && sharedLockAcquired) {
                try {
                    releaseSharedLock();
                } catch (SQLException exception) {
                    releaseFailure = exception;
                }
            }
            operationLock.unlock();
            if (releaseFailure != null) {
                if (failure == null) {
                    failure = releaseFailure;
                } else {
                    failure.addSuppressed(releaseFailure);
                }
            }
        }
        if (failure instanceof SQLException exception) {
            throw exception;
        }
        if (failure instanceof RuntimeException exception) {
            throw exception;
        }
        if (failure instanceof Error error) {
            throw error;
        }
        return result;
    }

    boolean isExclusiveStateHeldByCurrentThread() {
        return operationLock.isHeldByCurrentThread();
    }

    private void acquireSharedLock() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                 "SELECT GET_LOCK(CONCAT('sinnercred:', LEFT(SHA2(DATABASE(), 256), 50)), 10)")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("Timed out waiting for the shared SinnerCred database lock");
            }
        }
    }

    private void releaseSharedLock() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                 "SELECT RELEASE_LOCK(CONCAT('sinnercred:', LEFT(SHA2(DATABASE(), 256), 50)))")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("Could not release the shared SinnerCred database lock");
            }
        }
    }

    private static boolean columnExists(Connection connection, String table, String column) throws SQLException {
        try (ResultSet columns = connection.getMetaData().getColumns(connection.getCatalog(), null, table, null)) {
            while (columns.next()) {
                if (column.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean initialized() throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT meta_value FROM sc_meta WHERE meta_key = ?")) {
            query.setString(1, "initialized");
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    void load(Map<UUID, Double> coins, Map<UUID, Double> credits,
              Map<String, SinnerCredPlugin.CreditTokenRecord> tokens) throws SQLException {
        withExclusiveState(() -> {
            loadLocked(coins, credits, tokens);
            return null;
        });
    }

    private void loadLocked(Map<UUID, Double> coins, Map<UUID, Double> credits,
                            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens) throws SQLException {
        coins.clear();
        credits.clear();
        tokens.clear();
        try (Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT player_id, coins, credits FROM sc_balances")) {
            while (result.next()) {
                UUID id = parseUuid(result.getString(1));
                double coin = result.getDouble(2);
                double credit = result.getDouble(3);
                if (!Double.isFinite(coin) || coin < 0 || !Double.isFinite(credit) || credit < 0) {
                    throw new SQLException("Invalid stored balance for " + id);
                }
                coins.put(id, coin);
                credits.put(id, credit);
            }
        }
        try (Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT token_id, owner_id, owner_name, amount, redeemer, created_at, redeemed_at, status, source, holder, location, last_event, destruction, last_seen FROM sc_tokens")) {
            while (result.next()) {
                String id = result.getString(1);
                parseUuid(id);
                if (!Double.isFinite(result.getDouble(4)) || result.getDouble(4) <= 0) {
                    throw new SQLException("Invalid stored amount for token " + id);
                }
                tokens.put(id, new SinnerCredPlugin.CreditTokenRecord(id, parseUuid(result.getString(2)),
                    result.getString(3), result.getDouble(4), result.getString(5), result.getLong(6),
                    result.getLong(7), result.getString(8), result.getString(9), result.getString(10),
                    result.getString(11), result.getString(12), result.getString(13), result.getLong(14)));
            }
        }
        savedCoins = Map.copyOf(coins);
        savedCredits = Map.copyOf(credits);
        savedTokens = Map.copyOf(tokens);
    }

    private UUID parseUuid(String value) throws SQLException {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new SQLException("Invalid UUID in SinnerCred database: " + value, exception);
        }
    }

    void save(Map<UUID, Double> coins, Map<UUID, Double> credits,
              Map<String, SinnerCredPlugin.CreditTokenRecord> tokens) throws SQLException {
        withExclusiveState(() -> {
            saveLocked(coins, credits, tokens);
            return null;
        });
    }

    private void saveLocked(Map<UUID, Double> coins, Map<UUID, Double> credits,
                            Map<String, SinnerCredPlugin.CreditTokenRecord> tokens) throws SQLException {
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_balances (player_id, coins, credits) VALUES (?, ?, ?)");
                 PreparedStatement update = connection.prepareStatement("UPDATE sc_balances SET coins = ?, credits = ? WHERE player_id = ?");
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM sc_balances WHERE player_id = ?")) {
                var ids = new HashSet<>(coins.keySet());
                ids.addAll(credits.keySet());
                var previous = new HashSet<>(savedCoins.keySet());
                previous.addAll(savedCredits.keySet());
                for (UUID id : ids) {
                    double coin = coins.getOrDefault(id, 0.0D);
                    double credit = credits.getOrDefault(id, 0.0D);
                    if (previous.remove(id)) {
                        if (Double.compare(coin, savedCoins.getOrDefault(id, 0.0D)) == 0
                            && Double.compare(credit, savedCredits.getOrDefault(id, 0.0D)) == 0) {
                            continue;
                        }
                        update.setDouble(1, coin);
                        update.setDouble(2, credit);
                        update.setString(3, id.toString());
                        update.addBatch();
                    } else {
                        insert.setString(1, id.toString());
                        insert.setDouble(2, coin);
                        insert.setDouble(3, credit);
                        insert.addBatch();
                    }
                }
                for (UUID id : previous) {
                    delete.setString(1, id.toString());
                    delete.addBatch();
                }
                delete.executeBatch();
                update.executeBatch();
                insert.executeBatch();
            }
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_tokens (token_id, owner_id, owner_name, amount, redeemer, created_at, redeemed_at, status, source, holder, location, last_event, destruction, last_seen) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
                 PreparedStatement update = connection.prepareStatement("UPDATE sc_tokens SET owner_id = ?, owner_name = ?, amount = ?, redeemer = ?, created_at = ?, redeemed_at = ?, status = ?, source = ?, holder = ?, location = ?, last_event = ?, destruction = ?, last_seen = ? WHERE token_id = ?");
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM sc_tokens WHERE token_id = ?");
                 PreparedStatement history = connection.prepareStatement("INSERT INTO sc_history (id, token_id, seen_at, holder, location, event_text) VALUES (?, ?, ?, ?, ?, ?)")) {
                for (String id : savedTokens.keySet()) {
                    if (!tokens.containsKey(id)) {
                        delete.setString(1, id);
                        delete.addBatch();
                    }
                }
                for (var record : tokens.values()) {
                    if (savedTokens.get(record.token()) == record) {
                        continue;
                    }
                    boolean exists = savedTokens.containsKey(record.token());
                    PreparedStatement statement = exists ? update : insert;
                    int column = 1;
                    if (!exists) {
                        statement.setString(column++, record.token());
                    }
                    statement.setString(column++, record.ownerId().toString());
                    statement.setString(column++, record.ownerName());
                    statement.setDouble(column++, record.amount());
                    statement.setString(column++, record.redeemer());
                    statement.setLong(column++, record.createdAt());
                    statement.setLong(column++, record.redeemedAt());
                    statement.setString(column++, record.status());
                    statement.setString(column++, record.source());
                    statement.setString(column++, record.lastKnownHolder());
                    statement.setString(column++, record.lastKnownLocation());
                    statement.setString(column++, record.lastEvent());
                    statement.setString(column++, record.destructionCause());
                    statement.setLong(column++, record.lastSeenAt());
                    if (exists) {
                        statement.setString(column, record.token());
                    }
                    statement.addBatch();
                    history.setString(1, UUID.randomUUID().toString());
                    history.setString(2, record.token());
                    history.setLong(3, record.lastSeenAt());
                    history.setString(4, record.lastKnownHolder());
                    history.setString(5, record.lastKnownLocation());
                    history.setString(6, record.lastEvent());
                    history.addBatch();
                }
                delete.executeBatch();
                update.executeBatch();
                insert.executeBatch();
                history.executeBatch();
            }
            if (!initialized()) {
                try (PreparedStatement insert = connection.prepareStatement("INSERT INTO sc_meta (meta_key, meta_value) VALUES (?, ?)")) {
                    insert.setString(1, "initialized");
                    insert.setString(2, "1");
                    insert.executeUpdate();
                }
            }
            connection.commit();
            savedCoins = Map.copyOf(coins);
            savedCredits = Map.copyOf(credits);
            savedTokens = Map.copyOf(tokens);
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    Connection connection() {
        return connection;
    }

    void settleKeepVote(String voteId, SinnerCredPlugin.CreditTokenRecord record) throws SQLException {
        withExclusiveState(() -> {
            settleKeepVoteLocked(voteId, record);
            return null;
        });
    }

    private void settleKeepVoteLocked(String voteId, SinnerCredPlugin.CreditTokenRecord record) throws SQLException {
        connection.setAutoCommit(false);
        try {
            long now = record.lastSeenAt();
            try (PreparedStatement updateToken = connection.prepareStatement(
                "UPDATE sc_tokens SET amount = ?, last_event = ?, last_seen = ? WHERE token_id = ? AND status = 'ACTIVE'");
                 PreparedStatement updateVote = connection.prepareStatement(
                     "UPDATE sc_votes SET status = 'KEEP' WHERE id = ? AND status = 'OPEN'");
                 PreparedStatement history = connection.prepareStatement(
                     "INSERT INTO sc_history (id, token_id, seen_at, holder, location, event_text) VALUES (?, ?, ?, ?, ?, ?)")) {
                updateToken.setDouble(1, record.amount());
                updateToken.setString(2, record.lastEvent());
                updateToken.setLong(3, now);
                updateToken.setString(4, record.token());
                if (updateToken.executeUpdate() != 1) {
                    throw new SQLException("Active token was not found while settling keep vote: " + record.token());
                }
                updateVote.setString(1, voteId);
                if (updateVote.executeUpdate() != 1) {
                    throw new SQLException("Vote was not open while settling keep decision: " + voteId);
                }
                history.setString(1, UUID.randomUUID().toString());
                history.setString(2, record.token());
                history.setLong(3, now);
                history.setString(4, record.lastKnownHolder());
                history.setString(5, record.lastKnownLocation());
                history.setString(6, record.lastEvent());
                history.executeUpdate();
            }
            connection.commit();
            Map<String, SinnerCredPlugin.CreditTokenRecord> updated = new java.util.HashMap<>(savedTokens);
            updated.put(record.token(), record);
            savedTokens = Map.copyOf(updated);
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    double balance(UUID playerId, boolean credits) throws SQLException {
        operationLock.lock();
        try (PreparedStatement query = connection.prepareStatement(
            "SELECT " + (credits ? "credits" : "coins") + " FROM sc_balances WHERE player_id = ?")) {
            query.setString(1, playerId.toString());
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return 0.0D;
                }
                double amount = result.getDouble(1);
                if (!Double.isFinite(amount) || amount < 0.0D) {
                    throw new SQLException("Invalid stored balance for " + playerId);
                }
                return amount;
            }
        } finally {
            operationLock.unlock();
        }
    }

    SinnerCredPlugin.CreditTokenRecord token(String token) throws SQLException {
        operationLock.lock();
        try (PreparedStatement query = connection.prepareStatement(
            "SELECT token_id, owner_id, owner_name, amount, redeemer, created_at, redeemed_at, status, source, holder, location, last_event, destruction, last_seen "
                + "FROM sc_tokens WHERE token_id = ?")) {
            query.setString(1, token);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return null;
                }
                if (!Double.isFinite(result.getDouble(4)) || result.getDouble(4) <= 0) {
                    throw new SQLException("Invalid stored amount for token " + token);
                }
                return new SinnerCredPlugin.CreditTokenRecord(result.getString(1), parseUuid(result.getString(2)),
                    result.getString(3), result.getDouble(4), result.getString(5), result.getLong(6),
                    result.getLong(7), result.getString(8), result.getString(9), result.getString(10),
                    result.getString(11), result.getString(12), result.getString(13), result.getLong(14));
            }
        } finally {
            operationLock.unlock();
        }
    }

    List<History> history(String token) throws SQLException {
        List<History> entries = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement("SELECT seen_at, holder, location, event_text FROM sc_history WHERE token_id = ? ORDER BY seen_at DESC LIMIT 10")) {
            query.setString(1, token);
            try (ResultSet result = query.executeQuery()) {
                while (result.next() && entries.size() < 10) {
                    entries.add(new History(result.getLong(1), result.getString(2), result.getString(3), result.getString(4)));
                }
            }
        }
        return entries;
    }

    record History(long seenAt, String holder, String location, String event) {}

    @Override
    public void close() throws SQLException {
        SQLException failure = null;
        try {
            connection.close();
        } catch (SQLException exception) {
            failure = exception;
        }
        try {
            if (fileLock != null && fileLock.isValid()) {
                fileLock.release();
            }
            if (lockChannel != null) {
                lockChannel.close();
            }
        } catch (IOException exception) {
            if (failure == null) {
                failure = new SQLException("Unable to release database lock", exception);
            } else {
                failure.addSuppressed(exception);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
