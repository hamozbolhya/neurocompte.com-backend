package com.pacioli.core.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Centralized money arithmetic. All HT / TVA / TTC sums, comparisons and
 * conversions go through {@link BigDecimal} — never {@code double} operators.
 */
public final class MoneyCalculator {

    public static final String MULTI_VALUE_SEPARATOR = " ; ";

    private static final int MONEY_SCALE = 2;
    private static final int RATE_SCALE = 10;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private MoneyCalculator() {
    }

    public static BigDecimal parseAmount(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim().replace(" ", "").replace(',', '.');
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static BigDecimal fromDouble(Double value) {
        if (value == null) {
            return null;
        }
        return BigDecimal.valueOf(value);
    }

    public static BigDecimal sum(Collection<BigDecimal> amounts) {
        if (amounts == null || amounts.isEmpty()) {
            return null;
        }
        BigDecimal total = BigDecimal.ZERO;
        boolean any = false;
        for (BigDecimal amount : amounts) {
            if (amount == null) {
                continue;
            }
            total = total.add(amount);
            any = true;
        }
        return any ? total : null;
    }

    public static BigDecimal add(BigDecimal left, BigDecimal right) {
        if (left == null && right == null) {
            return null;
        }
        return zeroIfNull(left).add(zeroIfNull(right));
    }

    public static BigDecimal subtract(BigDecimal left, BigDecimal right) {
        if (left == null && right == null) {
            return null;
        }
        return zeroIfNull(left).subtract(zeroIfNull(right));
    }

    public static BigDecimal multiply(BigDecimal amount, BigDecimal factor) {
        if (amount == null || factor == null) {
            return null;
        }
        return amount.multiply(factor).setScale(MONEY_SCALE, ROUNDING);
    }

    public static boolean amountsEqual(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == null && right == null;
        }
        return left.setScale(MONEY_SCALE, ROUNDING)
                .compareTo(right.setScale(MONEY_SCALE, ROUNDING)) == 0;
    }

    /**
     * Legacy path only (pieces without Metadata). Metadata amounts must not go through this.
     */
    public static BigDecimal htFromTtc(BigDecimal totalTTC, BigDecimal taxRatePercent) {
        if (totalTTC == null || taxRatePercent == null) {
            return null;
        }
        BigDecimal divisor = BigDecimal.ONE.add(taxRatePercent.divide(ONE_HUNDRED, RATE_SCALE, ROUNDING));
        return totalTTC.divide(divisor, MONEY_SCALE, ROUNDING);
    }

    /**
     * Legacy path only (pieces without Metadata). Metadata amounts must not go through this.
     */
    public static BigDecimal tvaFromTtc(BigDecimal totalTTC, BigDecimal taxRatePercent) {
        if (totalTTC == null || taxRatePercent == null) {
            return null;
        }
        return totalTTC.multiply(taxRatePercent).divide(ONE_HUNDRED, MONEY_SCALE, ROUNDING);
    }

    public static Double toDouble(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(MONEY_SCALE, ROUNDING).doubleValue();
    }

    public static String toExactString(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(MONEY_SCALE, ROUNDING).stripTrailingZeros().toPlainString();
    }

    public static String join(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        boolean anyValue = values.stream().anyMatch(v -> v != null && !v.isEmpty());
        if (!anyValue) {
            return null;
        }
        return values.stream()
                .map(v -> v == null ? "" : v)
                .collect(Collectors.joining(MULTI_VALUE_SEPARATOR));
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
