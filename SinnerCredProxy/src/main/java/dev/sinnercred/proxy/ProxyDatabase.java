package dev.sinnercred.proxy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

final class ProxyDatabase {
    @FunctionalInterface
    interface ConnectionFactory {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    private interface SqlOperation<T> {
        T run(Connection connection) throws SQLException;
    }

    record Balances(double coins, double credits) {
        double value(ProxyCurrency currency) {
            return currency == ProxyCurrency.COINS ? coins : credits;
        }

        Balances with(ProxyCurrency currency, double value) {
            return currency == ProxyCurrency.COINS
                ? new Balances(value, credits)
                : new Balances(coins, value);
        }
    }

    record TransferResult(boolean transferred, double senderBalance, double recipientBalance) {
    }

    record ChangeResult(boolean changed, double balance) {
    }

    enum Mutation {
        ADD,
        SET,
        TAKE
    }

    private final ConnectionFactory connections;
    private final boolean mysql;

    static ProxyDatabase open(ProxySettings settings) throws SQLException {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver", true, ProxyDatabase.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new SQLException("The MySQL JDBC driver could not be loaded.", exception);
        }
        return new ProxyDatabase(
            () -> DriverManager.getConnection(settings.jdbcUrl(), settings.connectionProperties()), true);
    }

    ProxyDatabase(ConnectionFactory connections, boolean mysql) {
        this.connections = connections;
        this.mysql = mysql;
    }

    void verify() throws SQLException {
        try (Connection connection = connections.open();
             PreparedStatement initialized = connection.prepareStatement(
                 "SELECT meta_value FROM sc_meta WHERE meta_key = 'initialized'");
             ResultSet result = initialized.executeQuery()) {
            if (!result.next() || !"1".equals(result.getString("meta_value"))) {
                throw new SQLException("SinnerCred has not initialized this database yet.");
            }
            try (Statement statement = connection.createStatement()) {
                statement.executeQuery("SELECT player_id, coins, credits FROM sc_balances WHERE 1 = 0").close();
            }
        }
    }

    Balances balances(UUID playerId) throws SQLException {
        try (Connection connection = connections.open()) {
            return readBalances(connection, playerId);
        }
    }

    TransferResult transfer(UUID sender, UUID recipient, ProxyCurrency currency, double amount) throws SQLException {
        if (sender.equals(recipient) || !Double.isFinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("Invalid transfer.");
        }
        return inSharedTransaction(connection -> {
            Balances senderCurrent = readBalances(connection, sender);
            Balances recipientCurrent = readBalances(connection, recipient);
            double senderBalance = senderCurrent.value(currency);
            double recipientBalance = recipientCurrent.value(currency);
            if (senderBalance < amount) {
                return new TransferResult(false, senderBalance, recipientBalance);
            }
            double[] updated;
            try {
                updated = ProxyMoney.transfer(senderBalance, recipientBalance, amount);
            } catch (IllegalArgumentException exception) {
                throw new SQLException("The transfer cannot be represented safely.", exception);
            }
            persist(connection, sender, senderCurrent.with(currency, updated[0]));
            persist(connection, recipient, recipientCurrent.with(currency, updated[1]));
            return new TransferResult(true, updated[0], updated[1]);
        });
    }

    ChangeResult change(UUID playerId, ProxyCurrency currency, Mutation mutation, double amount) throws SQLException {
        if (!Double.isFinite(amount) || amount < 0
            || (mutation != Mutation.SET && amount == 0)) {
            throw new IllegalArgumentException("Invalid balance change.");
        }
        return inSharedTransaction(connection -> {
            Balances current = readBalances(connection, playerId);
            double balance = current.value(currency);
            if (mutation == Mutation.TAKE && balance < amount) {
                return new ChangeResult(false, balance);
            }
            double updated;
            try {
                updated = switch (mutation) {
                    case SET -> amount;
                    case ADD -> ProxyMoney.adjust(balance, amount, false);
                    case TAKE -> ProxyMoney.adjust(balance, amount, true);
                };
            } catch (IllegalArgumentException exception) {
                throw new SQLException("The balance change cannot be represented safely.", exception);
            }
            persist(connection, playerId, current.with(currency, updated));
            return new ChangeResult(true, updated);
        });
    }

    private <T> T inSharedTransaction(SqlOperation<T> operation) throws SQLException {
        try (Connection connection = connections.open()) {
            boolean lockAcquired = false;
            Throwable failure = null;
            try {
                if (mysql) {
                    acquireSharedLock(connection);
                    lockAcquired = true;
                }
                connection.setAutoCommit(false);
                try {
                    T result = operation.run(connection);
                    connection.commit();
                    return result;
                } catch (SQLException | RuntimeException | Error exception) {
                    failure = exception;
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackFailure) {
                        exception.addSuppressed(rollbackFailure);
                    }
                    throw exception;
                }
            } catch (SQLException | RuntimeException | Error exception) {
                failure = exception;
                throw exception;
            } finally {
                if (lockAcquired) {
                    try {
                        releaseSharedLock(connection);
                    } catch (SQLException releaseFailure) {
                        if (failure != null) {
                            failure.addSuppressed(releaseFailure);
                        } else {
                            throw releaseFailure;
                        }
                    }
                }
            }
        }
    }

    private static void acquireSharedLock(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                 "SELECT GET_LOCK(CONCAT('sinnercred:', LEFT(SHA2(DATABASE(), 256), 50)), 10)")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("Timed out waiting for the shared SinnerCred database lock.");
            }
        }
    }

    private static void releaseSharedLock(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                 "SELECT RELEASE_LOCK(CONCAT('sinnercred:', LEFT(SHA2(DATABASE(), 256), 50)))")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("Could not release the shared SinnerCred database lock.");
            }
        }
    }

    private static Balances readBalances(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
            "SELECT coins, credits FROM sc_balances WHERE player_id = ?")) {
            query.setString(1, playerId.toString());
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) {
                    return new Balances(0, 0);
                }
                try {
                    return new Balances(
                        ProxyMoney.storedBalance(result.getDouble("coins")),
                        ProxyMoney.storedBalance(result.getDouble("credits")));
                } catch (IllegalArgumentException exception) {
                    throw new SQLException("Invalid SinnerCred balance for " + playerId + ".", exception);
                }
            }
        }
    }

    private static void persist(Connection connection, UUID playerId, Balances balances) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
            "UPDATE sc_balances SET coins = ?, credits = ? WHERE player_id = ?")) {
            update.setDouble(1, balances.coins());
            update.setDouble(2, balances.credits());
            update.setString(3, playerId.toString());
            if (update.executeUpdate() != 0) {
                return;
            }
        }
        try (PreparedStatement exists = connection.prepareStatement(
            "SELECT 1 FROM sc_balances WHERE player_id = ?")) {
            exists.setString(1, playerId.toString());
            try (ResultSet result = exists.executeQuery()) {
                if (result.next()) {
                    return;
                }
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(
            "INSERT INTO sc_balances (player_id, coins, credits) VALUES (?, ?, ?)")) {
            insert.setString(1, playerId.toString());
            insert.setDouble(2, balances.coins());
            insert.setDouble(3, balances.credits());
            insert.executeUpdate();
        }
    }
}
