package com.zs.procurement.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Result of automatic sourcing for a new sales order.
 *
 * @param netShortage         quantity that had to be sourced (zero if stock and open POs suffice)
 * @param purchaseOrderNumbers purchase orders placed, cheapest supplier first
 * @param uncoveredQuantity   quantity no supplier could cover
 * @param message             human-readable summary for factory staff
 * @param productionBatchNumbers production batches planned for products made in the factory
 */
public record SourcingOutcome(BigDecimal netShortage, List<String> purchaseOrderNumbers,
                              BigDecimal uncoveredQuantity, String message, List<String> productionBatchNumbers) {

    public SourcingOutcome(BigDecimal netShortage, List<String> purchaseOrderNumbers, BigDecimal uncoveredQuantity, String message) {
        this(netShortage, purchaseOrderNumbers, uncoveredQuantity, message, List.of());
    }

    public boolean hasUncoveredShortage() {
        return uncoveredQuantity.compareTo(BigDecimal.ZERO) > 0;
    }
}
