package com.zs.procurement.service;

import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits a shortage across suppliers: the cheapest supplier first, up to its maximum supply
 * quantity; then the next cheapest for the remainder, and so on. On equal price the nearest
 * supplier goes first (see {@link SupplierService#SOURCING_PREFERENCE}).
 * <p>
 * Pure function with no I/O, so the sourcing rule can be tested in isolation.
 */
public final class SourcingPlanner {

    private SourcingPlanner() {
    }

    /**
     * @param shortage  quantity to source (positive)
     * @param allocations quantity assigned to each supplier, in sourcing order
     * @param uncovered quantity no supplier can cover (zero when fully sourced)
     */
    public record Plan(BigDecimal shortage, List<Allocation> allocations, BigDecimal uncovered) {

        public boolean fullyCovered() {
            return uncovered.compareTo(BigDecimal.ZERO) == 0;
        }

        public BigDecimal coveredQuantity() {
            return shortage.subtract(uncovered);
        }
    }

    /** A quantity to order from one supplier's offer. */
    public record Allocation(SupplierProduct offer, BigDecimal quantity) {

        public BigDecimal amount() {
            return quantity.multiply(offer.getUnitPrice());
        }
    }

    public static Plan plan(List<SupplierProduct> offers, BigDecimal shortage) {
        List<SupplierProduct> ordered = offers.stream().sorted(SupplierService.SOURCING_PREFERENCE).toList();
        List<Allocation> allocations = new ArrayList<>();
        BigDecimal remaining = shortage;
        for (SupplierProduct offer : ordered) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal quantity = remaining.min(offer.getMaxSupplyQuantity());
            allocations.add(new Allocation(offer, quantity));
            remaining = remaining.subtract(quantity);
        }
        return new Plan(shortage, List.copyOf(allocations), remaining.max(BigDecimal.ZERO));
    }
}
