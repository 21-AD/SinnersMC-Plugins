package dev.sinnercred;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PaymentTest {
    @Test
    void movesValueBetweenBalances() {
        assertArrayEquals(new double[] {9.9, 2.1}, Payment.balances(10, 2, 0.1));
        assertArrayEquals(new double[] {0, 12}, Payment.balances(10, 2, 10));
    }

    @Test
    void rejectsInvalidAmountsAndUnsafeTransfers() {
        for (String value : new String[] {"0", "-1", "NaN", "Infinity", "0.001", "1e999"}) {
            assertThrows(IllegalArgumentException.class, () -> Payment.parseAmount(value, 2));
        }
        assertThrows(IllegalArgumentException.class, () -> Payment.balances(1, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> Payment.balances(1e30, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> Payment.balances(2, 1e30, 1));
    }

    @Test
    void economyAdjustmentRejectsInvalidOrUnrepresentableValues() {
        assertEquals(9.9, Payment.adjust(10, 0.1, true));
        assertEquals(10.1, Payment.adjust(10, 0.1, false));
        assertThrows(IllegalArgumentException.class, () -> Payment.adjust(1, 2, true));
        assertThrows(IllegalArgumentException.class, () -> Payment.adjust(1, Double.NaN, false));
        assertThrows(IllegalArgumentException.class, () -> Payment.adjust(1e30, 1, false));
    }
}
