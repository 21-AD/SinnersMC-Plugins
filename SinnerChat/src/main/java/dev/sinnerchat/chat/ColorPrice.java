package dev.sinnerchat.chat;

import java.util.OptionalDouble;

public final class ColorPrice {
    private ColorPrice() {
    }

    public static OptionalDouble parse(Object value, boolean missingIsFree) {
        if (value == null) {
            return missingIsFree ? OptionalDouble.of(0) : OptionalDouble.empty();
        }
        if (!(value instanceof Number number)) {
            return OptionalDouble.empty();
        }
        double amount = number.doubleValue();
        return Double.isFinite(amount) && amount >= 0 ? OptionalDouble.of(amount) : OptionalDouble.empty();
    }
}
