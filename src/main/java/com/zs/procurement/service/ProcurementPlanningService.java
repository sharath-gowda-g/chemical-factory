package com.zs.procurement.service;

import com.zs.inventory.service.InventoryStockService;
import com.zs.procurement.dto.SourcingOutcome;
import com.zs.procurement.dto.SourcingPlanResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.service.SourcingPlanner.Allocation;
import com.zs.procurement.service.SourcingPlanner.Plan;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Automatic sourcing of raw material shortages from the supplier catalog.
 * <p>
 * When a customer order is placed, the <b>net shortage</b> of its chemical is computed across all
 * open orders:
 * <pre>
 *   net shortage = demand of all confirmed sales orders
 *                - (released + quarantine stock)
 *                - quantity already on open purchase orders
 * </pre>
 * Counting stock awaiting QC and open purchase orders means the same gap is never ordered twice.
 * The shortage is then split across suppliers by {@link SourcingPlanner} (cheapest first, up to
 * each supplier's maximum; nearest first on equal price) and one purchase order is placed per
 * supplier. Whatever no supplier can cover is reported as an uncovered shortage.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProcurementPlanningService {

    private final ProductService productService;
    private final SalesOrderService salesOrderService;
    private final InventoryStockService inventoryStockService;
    private final SupplierService supplierService;
    private final PurchaseOrderService purchaseOrderService;
    private final MaterialRequirementService materialRequirementService;

    /**
     * Sources the shortage created by a newly placed sales order, placing purchase orders
     * automatically. Runs in the caller's transaction, so the order and its purchase orders
     * commit (or roll back) together.
     *
     * @param salesOrderId the order just placed
     * @return what was ordered and what remains uncovered
     */
    @Transactional
    public SourcingOutcome sourceShortageForNewOrder(Long salesOrderId) {
        SalesOrder order = salesOrderService.getSalesOrderEntity(salesOrderId);
        // Serialize sourcing per chemical (two simultaneous orders must not both order the same gap);
        // lock in product-id order so concurrent multi-line orders can never deadlock.
        List<Product> products = order.getLines().stream()
                .map(l -> l.getProduct().getId())
                .distinct()
                .sorted()
                .map(productService::lockProductForUpdate)
                .toList();

        Map<Product, Plan> plans = new LinkedHashMap<>();
        for (SalesOrderLine line : order.getLines()) {
            Product product = products.stream().filter(p -> p.getId().equals(line.getProduct().getId())).findFirst().orElseThrow();
            BigDecimal shortage = netShortage(product.getId());
            plans.put(product, shortage.compareTo(BigDecimal.ZERO) > 0
                    ? SourcingPlanner.plan(supplierService.getOfferEntitiesForProduct(product.getId()), shortage)
                    : null);
        }

        Map<Allocation, String> poByAllocation = placePurchaseOrders(order, plans);
        List<String> placed = poByAllocation.values().stream().distinct().toList();
        BigDecimal totalShortage = plans.values().stream().filter(Objects::nonNull).map(Plan::shortage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalUncovered = plans.values().stream().filter(Objects::nonNull).map(Plan::uncovered)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String message = plans.entrySet().stream()
                .map(e -> e.getValue() == null
                        ? String.format("No purchase needed: stock and open purchase orders cover all open demand for %s.", e.getKey().getCode())
                        : describe(e.getKey(), e.getValue(), poByAllocation))
                .collect(Collectors.joining(" | "));
        SourcingOutcome outcome = new SourcingOutcome(totalShortage, placed, totalUncovered, message);

        materialRequirementService.recordSourcingOutcome(salesOrderId, outcome.message());
        log.info("Sourcing for {}: {}", order.getOrderNumber(), outcome.message());
        return outcome;
    }

    /** Shows how a quantity would be sourced today, without placing any purchase order. */
    @Transactional(readOnly = true)
    public SourcingPlanResponse previewPlan(Long productId, BigDecimal quantity) {
        Product product = productService.getProductEntity(productId);
        Plan plan = SourcingPlanner.plan(supplierService.getOfferEntitiesForProduct(productId), quantity);
        return SourcingPlanResponse.from(product, plan);
    }

    // ------------------------------------------------------------------ internals

    private BigDecimal netShortage(Long productId) {
        BigDecimal openDemand = salesOrderService.getOpenDemandQuantity(productId);
        BigDecimal stock = inventoryStockService.getStockLevel(productId).total();
        BigDecimal onOrder = purchaseOrderService.getOpenOrderedQuantity(productId);
        return openDemand.subtract(stock).subtract(onOrder).max(BigDecimal.ZERO);
    }

    /**
     * Places one purchase order per supplier (one line per chemical) and returns, for every
     * allocation, the number of the purchase order it was placed on.
     */
    private Map<Allocation, String> placePurchaseOrders(SalesOrder order, Map<Product, Plan> plans) {
        Map<Supplier, List<Allocation>> bySupplier = new LinkedHashMap<>();
        for (Plan plan : plans.values()) {
            if (plan == null) {
                continue;
            }
            for (Allocation allocation : plan.allocations()) {
                bySupplier.computeIfAbsent(allocation.offer().getSupplier(), s -> new ArrayList<>()).add(allocation);
            }
        }
        Map<Allocation, String> poByAllocation = new IdentityHashMap<>();
        int sequence = 1;
        for (Map.Entry<Supplier, List<Allocation>> entry : bySupplier.entrySet()) {
            String poNumber = String.format("PO-AUTO-%d-%d", order.getId(), sequence++);
            String notes = "Auto-placed for sales order " + order.getOrderNumber() + " at catalog prices: "
                    + entry.getValue().stream()
                    .map(a -> String.format("%s @ ₹%s/%s (max %s per order)", a.offer().getProduct().getCode(),
                            plain(a.offer().getUnitPrice()), a.offer().getProduct().getUnitOfMeasure(),
                            plain(a.offer().getMaxSupplyQuantity())))
                    .collect(Collectors.joining("; ")) + ".";
            PurchaseOrder po = purchaseOrderService.createFromOffers(entry.getKey(), entry.getValue(), poNumber, notes);
            entry.getValue().forEach(a -> poByAllocation.put(a, po.getPoNumber()));
        }
        return poByAllocation;
    }

    private static String describe(Product product, Plan plan, Map<Allocation, String> poByAllocation) {
        String unit = product.getUnitOfMeasure().name();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Shortage of %s %s %s. ", plain(plan.shortage()), unit, product.getCode()));
        if (plan.allocations().isEmpty()) {
            sb.append("No supplier in the catalog supplies this chemical.");
        } else {
            sb.append("Purchase orders placed: ");
            sb.append(plan.allocations().stream()
                    .map(a -> String.format("%s → %s %s %s @ ₹%s", poByAllocation.get(a),
                            a.offer().getSupplier().getSupplierCode(), plain(a.quantity()), unit, plain(a.offer().getUnitPrice())))
                    .collect(Collectors.joining("; ")));
            sb.append('.');
        }
        if (!plan.fullyCovered()) {
            String advice = plan.allocations().isEmpty()
                    ? "add this chemical to a supplier's catalog or buy it manually."
                    : "supplier capacity is not enough; arrange another supplier.";
            sb.append(String.format(" SHORTAGE NOT COVERED: %s %s — %s", plain(plan.uncovered()), unit, advice));
        }
        return sb.toString();
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
