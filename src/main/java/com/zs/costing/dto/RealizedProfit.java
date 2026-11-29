package com.zs.costing.dto;

import java.math.BigDecimal;

/**
 * Actual (realized) costing of a dispatched order, based on the lots really consumed.
 *
 * @param totalCost              landed raw material cost of consumed lots plus production cost
 * @param unitCost               total cost per ordered unit (4 decimals, HALF_UP)
 * @param grossProfit            order revenue minus total cost
 * @param profitMarginPercentage gross profit as a percentage of revenue
 */
public record RealizedProfit(BigDecimal totalCost, BigDecimal unitCost, BigDecimal grossProfit,
                             BigDecimal profitMarginPercentage) {
}
