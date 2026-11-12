package dev.sinnercred;

import java.math.BigDecimal;

final class Payment {
    private Payment() {
    }

    static double parseAmount(String input, int decimals) {
        BigDecimal value = new BigDecimal(input);
        if (value.signum() <= 0 || value.stripTrailingZeros().scale() > decimals) {
            throw new IllegalArgumentException("Invalid payment amount");
        }
        double amount = value.doubleValue();
        if (!Double.isFinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("Invalid payment amount");
        }
        return amount;
    }

    static double[] balances(double sender, double recipient, double amount) {
        BigDecimal value = BigDecimal.valueOf(amount);
        BigDecimal remaining = BigDecimal.valueOf(sender).subtract(value);
        BigDecimal received = BigDecimal.valueOf(recipient).add(value);
        double newSender = remaining.doubleValue();
        double newRecipient = received.doubleValue();
        if (remaining.signum() < 0 || !Double.isFinite(newRecipient)
            || newSender >= sender || newRecipient <= recipient
            || BigDecimal.valueOf(newSender).compareTo(remaining) != 0
            || BigDecimal.valueOf(newRecipient).compareTo(received) != 0) {
            throw new IllegalArgumentException("Payment cannot be represented");
        }
        return new double[] {newSender, newRecipient};
    }

    static double adjust(double balance, double amount, boolean withdrawal) {
        if (!Double.isFinite(balance) || balance < 0 || !Double.isFinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("Invalid balance or amount");
        }
        BigDecimal result = BigDecimal.valueOf(balance)
            .add(BigDecimal.valueOf(withdrawal ? -amount : amount));
        double updated = result.doubleValue();
        if (result.signum() < 0 || !Double.isFinite(updated)
            || BigDecimal.valueOf(updated).compareTo(result) != 0) {
            throw new IllegalArgumentException("Balance cannot be represented");
        }
        return updated;
    }
}
