package dev.sinnercred.proxy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProxyMoneyTest {
    @Test
    void parsesPaymentsAndOptionalZeroAdminSet() {
        assertEquals(1.25, ProxyMoney.parse("1.250", 2, false));
        assertEquals(0.0, ProxyMoney.parse("0", 2, true));
        for (String amount : new String[] {"0", "-1", "NaN", "Infinity", "0.001", "1e999"}) {
            assertThrows(IllegalArgumentException.class, () -> ProxyMoney.parse(amount, 2, false));
        }
    }

    @Test
    void calculatesRepresentableTransfersAndBalanceChanges() {
        assertArrayEquals(new double[] {9.9, 2.1}, ProxyMoney.transfer(10, 2, 0.1));
        assertEquals(10.1, ProxyMoney.adjust(10, 0.1, false));
        assertEquals(9.9, ProxyMoney.adjust(10, 0.1, true));
        assertThrows(IllegalArgumentException.class, () -> ProxyMoney.transfer(1, 0, 2));
        assertThrows(IllegalArgumentException.class, () -> ProxyMoney.adjust(1, 2, true));
    }
}
