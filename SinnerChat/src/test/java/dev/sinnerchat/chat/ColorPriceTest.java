package dev.sinnerchat.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorPriceTest {
    @Test
    void missingCoinPricesAreNotFreeAndExistingCreditDefaultsStayFree() {
        assertTrue(ColorPrice.parse(null, false).isEmpty());
        assertEquals(0, ColorPrice.parse(null, true).orElseThrow());
        assertEquals(25, ColorPrice.parse(25, false).orElseThrow());
    }

    @Test
    void invalidPricesCannotBePurchased() {
        for (Object value : new Object[] {"25", -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertTrue(ColorPrice.parse(value, false).isEmpty());
        }
    }
}
