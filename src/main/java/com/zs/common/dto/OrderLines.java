package com.zs.common.dto;

import com.zs.common.enums.UnitOfMeasure;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared rules for order requests that accept either a {@code lines} list or the legacy
 * single-product fields (kept so existing API clients keep working).
 */
public final class OrderLines {

    private OrderLines() {
    }

    /** True when exactly one of the two forms is used, and it is complete. */
    public static boolean isValidForm(List<OrderLineRequest> lines, Long productId, BigDecimal quantity, BigDecimal unitPrice) {
        boolean hasLines = lines != null && !lines.isEmpty();
        boolean hasSingle = productId != null;
        if (hasLines == hasSingle) {
            return false;
        }
        return hasLines || (quantity != null && unitPrice != null);
    }

    /** True when no chemical appears twice. */
    public static boolean hasDistinctProducts(List<OrderLineRequest> lines) {
        if (lines == null) {
            return true;
        }
        Set<Long> seen = new HashSet<>();
        return lines.stream().allMatch(l -> l.getProductId() == null || seen.add(l.getProductId()));
    }

    /** The lines to create, whichever form the request used. */
    public static List<OrderLineRequest> normalize(List<OrderLineRequest> lines, Long productId, BigDecimal quantity,
                                                   BigDecimal unitPrice, UnitOfMeasure unit) {
        if (lines != null && !lines.isEmpty()) {
            return lines;
        }
        return List.of(OrderLineRequest.builder().productId(productId).orderedQuantity(quantity).unitPrice(unitPrice).unit(unit).build());
    }
}
