package dev.sinnercred.proxy;

import net.md_5.bungee.config.Configuration;

import java.util.Locale;
import java.util.Properties;
import java.util.Set;

record ProxySettings(String host, int port, String database, String username, String password,
                     String sslMode, int decimals, String commandLabel, String commandAlias) {
    private static final Set<String> SSL_MODES =
        Set.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY");

    static ProxySettings from(Configuration config) {
        String host = config.getString("database.mysql.host", "localhost");
        int port = config.getInt("database.mysql.port", 3306);
        String database = config.getString("database.mysql.database", "sinnercred");
        String username = config.getString("database.mysql.username", "sinnercred");
        String password = config.getString("database.mysql.password", "");
        String sslMode = config.getString("database.mysql.ssl-mode", "REQUIRED").toUpperCase(Locale.ROOT);
        int decimals = config.getInt("currency.decimals", 2);
        String commandLabel = config.getString("command.label", "sinnercredproxy").toLowerCase(Locale.ROOT);
        String commandAlias = config.getString("command.alias", "scp").toLowerCase(Locale.ROOT);

        if (host == null || !host.matches("[A-Za-z0-9.-]+")
            || port < 1 || port > 65535
            || database == null || !database.matches("[A-Za-z0-9_-]+")
            || username == null || username.isBlank()
            || !SSL_MODES.contains(sslMode)
            || decimals < 0 || decimals > 12
            || !validCommandLabel(commandLabel)
            || !validCommandLabel(commandAlias)
            || commandLabel.equals(commandAlias)) {
            throw new IllegalArgumentException("Invalid SinnerCredProxy configuration.");
        }
        return new ProxySettings(host, port, database, username, password, sslMode, decimals,
            commandLabel, commandAlias);
    }

    String jdbcUrl() {
        return "jdbc:mysql://" + host + ":" + port + "/" + database;
    }

    Properties connectionProperties() {
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "5000");
        properties.setProperty("sslMode", sslMode);
        return properties;
    }

    private static boolean validCommandLabel(String label) {
        return label != null && label.matches("[a-z0-9_-]+");
    }
}
