package dev.sinnercred.proxy;

import java.util.Locale;

enum ProxyCurrency {
    CREDITS("credits"),
    COINS("coins");

    private final String column;

    ProxyCurrency(String column) {
        this.column = column;
    }

    String column() {
        return column;
    }

    static ProxyCurrency parse(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "credit", "credits" -> CREDITS;
            case "coin", "coins" -> COINS;
            default -> throw new IllegalArgumentException("Unknown currency: " + value);
        };
    }
}
