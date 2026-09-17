package com.pacioli.core.utils;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyCalculatorTest {

    @Test
    void parseAmountAcceptsCommaAndDot() {
        assertEquals(new BigDecimal("20.00"), MoneyCalculator.parseAmount("20.00"));
        assertEquals(new BigDecimal("178.610"), MoneyCalculator.parseAmount("178,610"));
        assertNull(MoneyCalculator.parseAmount(""));
        assertNull(MoneyCalculator.parseAmount("   "));
    }

    @Test
    void sumTaxAmountsDoesNotUseDoubleArithmetic() {
        BigDecimal total = MoneyCalculator.sum(List.of(
                MoneyCalculator.parseAmount("33.936"),
                MoneyCalculator.parseAmount("12.591")
        ));
        assertEquals(new BigDecimal("46.527"), total);
    }

    @Test
    void htPlusTvaMismatchIsDetectedWithoutBlocking() {
        BigDecimal ht = MoneyCalculator.parseAmount("20.00");
        BigDecimal tva = MoneyCalculator.parseAmount("1.00");
        BigDecimal ttc = MoneyCalculator.parseAmount("20.00");
        BigDecimal htPlusTva = MoneyCalculator.add(ht, tva);
        assertFalse(MoneyCalculator.amountsEqual(htPlusTva, ttc));
    }

    @Test
    void amountsEqualIgnoresScale() {
        assertTrue(MoneyCalculator.amountsEqual(new BigDecimal("20.0"), new BigDecimal("20.00")));
    }

    @Test
    void joinKeepsOrderAndSeparator() {
        assertEquals("19.00% ; 13.00%", MoneyCalculator.join(List.of("19.00%", "13.00%")));
        assertNull(MoneyCalculator.join(List.of("", "")));
        assertNull(MoneyCalculator.join(List.of()));
    }
}
