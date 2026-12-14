package dev.sinnercred.proxy;

import java.math.BigDecimal;

final class ProxyMoney {
    private ProxyMoney() {
    }

    static double parse(String input, int decimals, boolean allowZero) {
        if (input.length() > 64) {
            throw new IllegalArgumentException("Amount is too long.");
        }
        BigDecimal value = new BigDecimal(input);
        if (value.signum() < 0 || (!allowZero && value.signum() == 0)
            || value.stripTrailingZeros().scale() > decimals) {
            throw new IllegalArgumentException("Invalid amount.");
        }
        double amount = value.doubleValue();
        if (!Double.isFinite(amount) || BigDecimal.valueOf(amount).compareTo(value) != 0) {
            throw new IllegalArgumentException("Amount cannot be represented.");
        }
        return amount;
    }

    static double[] transfer(double sender, double recipient, double amount) {
        BigDecimal value = BigDecimal.valueOf(amount);
        BigDecimal remaining = BigDecimal.valueOf(sender).subtract(value);
        BigDecimal received = BigDecimal.valueOf(recipient).add(value);
        double newSender = remaining.doubleValue();
        double newRecipient = received.doubleValue();
        if (remaining.signum() < 0 || !Double.isFinite(newSender) || !Double.isFinite(newRecipient)
            || newSender >= sender || newRecipient <= recipient
            || BigDecimal.valueOf(newSender).compareTo(remaining) != 0
            || BigDecimal.valueOf(newRecipient).compareTo(received) != 0) {
            throw new IllegalArgumentException("Transfer cannot be represented.");
        }
        return new double[] {newSender, newRecipient};
    }

    static double adjust(double balance, double amount, boolean withdrawal) {
        if (!Double.isFinite(balance) || balance < 0 || !Double.isFinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("Invalid balance or amount.");
        }
        BigDecimal result = BigDecimal.valueOf(balance)
            .add(BigDecimal.valueOf(withdrawal ? -amount : amount));
        double updated = result.doubleValue();
        if (result.signum() < 0 || !Double.isFinite(updated)
            || BigDecimal.valueOf(updated).compareTo(result) != 0) {
            throw new IllegalArgumentException("Balance cannot be represented.");
        }
        return updated;
    }

    static double storedBalance(double value) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException("Invalid stored balance.");
        }
        return value;
    }
}
