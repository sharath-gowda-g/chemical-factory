package com.zs.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Shared money ratios. Kept free of any service so that business objects (entities) can use them.
 * Ratios use 4 decimals with HALF_UP rounding.
 */
public final class Money {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Money() {
    }

    /** total / quantity, or zero when the quantity is zero. */
    public static BigDecimal perUnit(BigDecimal total, BigDecimal quantity) {
        return quantity.compareTo(BigDecimal.ZERO) > 0
                ? total.divide(quantity, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
    }

    /** grossProfit as a percentage of revenue, or zero when there is no revenue. */
    public static BigDecimal marginPercent(BigDecimal grossProfit, BigDecimal revenue) {
        return revenue.compareTo(BigDecimal.ZERO) > 0
                ? grossProfit.divide(revenue, 4, RoundingMode.HALF_UP).multiply(HUNDRED)
                : BigDecimal.ZERO;
    }
}
