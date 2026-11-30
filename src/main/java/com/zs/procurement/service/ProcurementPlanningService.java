package com.zs.procurement.service;

import com.zs.common.enums.ProductType;
import com.zs.production.service.ProductionService;
import com.zs.inventory.service.InventoryStockService;
import com.zs.audit.Audited;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.procurement.dto.SourcingOutcome;
import com.zs.procurement.dto.SourcingPlanResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.service.SourcingPlanner.Allocation;
import com.zs.procurement.service.SourcingPlanner.Plan;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.service.SalesOrderService;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;
import com.zs.procurement.event.PurchaseOrderEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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
import java.util.Set;
import java.util.function.Function;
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
 * <p>
 * When a supplier <b>rejects</b> an automatic order, the shortage is sourced again the same way,
 * skipping every supplier that has already declined that chemical for the same sales order.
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
    private final ApplicationEventPublisher eventPublisher;
    private final ProductionService productionService;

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
        List<Long> productIds = order.getLines().stream().map(l -> l.getProduct().getId()).toList();
        SourcingOutcome outcome = source(productIds, productId -> Set.of(), order.getId(),
                "sales order " + order.getOrderNumber(), "", true);

        materialRequirementService.recordSourcingOutcome(salesOrderId, outcome.message());
        log.info("Sourcing for {}: {}", order.getOrderNumber(), outcome.message());
        return outcome;
    }

    /**
     * Re-sources the chemicals of a purchase order its supplier has just rejected, from the next
     * best suppliers. Suppliers that already declined a chemical for the same sales order are
     * skipped, so the search always moves on. Runs in the caller's transaction (the rejection and
     * the replacement orders commit together).
     *
     * @param rejectedPurchaseOrderId an order in status REJECTED
     * @return what was re-ordered and what remains uncovered
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_RESOURCED", entityType = "PurchaseOrder", entityId = "#rejectedPurchaseOrderId",
            details = "#result.message()")
    public SourcingOutcome resourceAfterRejection(Long rejectedPurchaseOrderId) {
        PurchaseOrder rejected = purchaseOrderService.getPurchaseOrderEntity(rejectedPurchaseOrderId);
        if (rejected.getStatus() != PurchaseOrderStatus.REJECTED) {
            throw new BusinessRuleViolationException("Purchase order " + rejected.getPoNumber() + " has not been rejected.");
        }
        List<Long> productIds = rejected.getLines().stream().map(l -> l.getProduct().getId()).toList();
        Long salesOrderId = rejected.getSourceSalesOrderId();
        String purpose = salesOrderId != null
                ? "sales order " + salesOrderService.getSalesOrderEntity(salesOrderId).getOrderNumber()
                + ", replacing " + rejected.getPoNumber()
                : "replacing " + rejected.getPoNumber();
        String header = String.format("%s was rejected by %s (%s). ", rejected.getPoNumber(),
                rejected.getSupplier().getSupplierCode(), rejected.getRejectionReason());

        SourcingOutcome outcome = source(productIds,
                productId -> purchaseOrderService.getSuppliersThatRejected(rejected, productId),
                salesOrderId, purpose, header);

        if (salesOrderId != null) {
            materialRequirementService.recordSourcingOutcome(salesOrderId, outcome.message());
        }
        log.info("Re-sourcing after rejection: {}", outcome.message());
        eventPublisher.publishEvent(new PurchaseOrderEvent(rejected.getId(), PurchaseOrderEvent.Type.RESOURCED, outcome.message()));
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

    /**
     * Plans and places purchase orders for the net shortage of each chemical.
     *
     * @param excludedSuppliers per chemical, suppliers not to use (e.g. those that rejected it)
     * @param salesOrderId      the sales order being served (numbers the orders PO-AUTO-&lt;id&gt;-n), or null
     * @param purpose           what the orders are for, written into their notes
     * @param messagePrefix     text put before the summary
     */
    private SourcingOutcome source(List<Long> productIds, Function<Long, Set<Long>> excludedSuppliers,
                                   Long salesOrderId, String purpose, String messagePrefix) {
        return source(productIds, excludedSuppliers, salesOrderId, purpose, messagePrefix, false);
    }

    /**
     * @param makeWhenPossible products with a recipe are made (a production batch is planned) instead
     *                         of bought; their raw materials are then sourced from suppliers
     */
    private SourcingOutcome source(List<Long> productIds, Function<Long, Set<Long>> excludedSuppliers,
                                   Long salesOrderId, String purpose, String messagePrefix, boolean makeWhenPossible) {
        List<Long> requested = productIds.stream().distinct().toList();
        List<Long> make = makeWhenPossible ? requested.stream().filter(productionService::canMake).toList() : List.of();
        List<Long> buy = new ArrayList<>(requested.stream().filter(id -> !make.contains(id)).toList());
        for (Long id : make) {
            productionService.getIngredientIds(id).stream().filter(c -> !buy.contains(c)).forEach(buy::add);
        }

        // Serialize sourcing per chemical (two simultaneous orders must not both order the same gap);
        // lock in product-id order so concurrent multi-line orders can never deadlock.
        Map<Long, Product> locked = new LinkedHashMap<>();
        java.util.stream.Stream.concat(make.stream(), buy.stream()).distinct().sorted()
                .forEach(id -> locked.put(id, productService.lockProductForUpdate(id)));

        // 1. Made products: plan a production batch for the shortage (its raw materials become demand).
        List<String> batches = new ArrayList<>();
        List<String> messages = new ArrayList<>();
        BigDecimal totalShortage = BigDecimal.ZERO;
        for (Long id : make) {
            Product product = locked.get(id);
            BigDecimal shortage = netShortage(id);
            if (shortage.signum() > 0) {
                String batch = productionService.planForSalesOrder(id, shortage, salesOrderId);
                batches.add(batch);
                totalShortage = totalShortage.add(shortage);
                messages.add(String.format("Shortage of %s %s %s. Production batch %s planned (made in the factory).",
                        plain(shortage), product.getUnitOfMeasure(), product.getCode(), batch));
            } else {
                messages.add(String.format("No production needed: stock and planned batches cover all open demand for %s.", product.getCode()));
            }
        }

        // 2. Bought products and the raw materials of made ones: order from suppliers.
        Map<Product, Plan> plans = new LinkedHashMap<>();
        Map<Product, Boolean> hadExclusions = new LinkedHashMap<>();
        for (Long id : buy) {
            Product product = locked.get(id);
            BigDecimal shortage = netShortage(id);
            Set<Long> excluded = excludedSuppliers.apply(id);
            hadExclusions.put(product, !excluded.isEmpty());
            List<SupplierProduct> offers = supplierService.getOfferEntitiesForProduct(id).stream()
                    .filter(o -> !excluded.contains(o.getSupplier().getId()))
                    .toList();
            plans.put(product, shortage.compareTo(BigDecimal.ZERO) > 0 ? SourcingPlanner.plan(offers, shortage) : null);
        }

        Map<Allocation, String> poByAllocation = placePurchaseOrders(plans, salesOrderId, purpose);
        List<String> placed = poByAllocation.values().stream().distinct().toList();
        totalShortage = totalShortage.add(plans.values().stream().filter(Objects::nonNull).map(Plan::shortage)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal totalUncovered = plans.values().stream().filter(Objects::nonNull).map(Plan::uncovered)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        plans.forEach((product, plan) -> messages.add(plan == null
                ? String.format("No purchase needed: stock and open purchase orders cover all open demand for %s.", product.getCode())
                : describe(product, plan, poByAllocation, hadExclusions.get(product))));
        return new SourcingOutcome(totalShortage, placed, totalUncovered, messagePrefix + String.join(" | ", messages), batches);
    }

    /**
     * What still has to be found for a chemical:
     * <pre>
     *   demand of confirmed sales orders + raw material planned batches still need
     *   - stock (released + quarantine) - open purchase orders - output of planned/running batches
     * </pre>
     */
    private BigDecimal netShortage(Long productId) {
        BigDecimal demand = salesOrderService.getOpenDemandQuantity(productId)
                .add(productionService.getPlannedMaterialDemand(productId));
        BigDecimal supply = inventoryStockService.getStockLevel(productId).total()
                .add(purchaseOrderService.getOpenOrderedQuantity(productId))
                .add(productionService.getUpcomingOutput(productId));
        return demand.subtract(supply).max(BigDecimal.ZERO);
    }

    /**
     * Places one purchase order per supplier (one line per chemical) and returns, for every
     * allocation, the number of the purchase order it was placed on.
     */
    private Map<Allocation, String> placePurchaseOrders(Map<Product, Plan> plans, Long salesOrderId, String purpose) {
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
        for (Map.Entry<Supplier, List<Allocation>> entry : bySupplier.entrySet()) {
            String poNumber = salesOrderId != null
                    ? purchaseOrderService.nextAutoPoNumber(salesOrderId)
                    : purchaseOrderService.nextPoNumber();
            String notes = "Auto-placed for " + purpose + " at catalog prices: "
                    + entry.getValue().stream()
                    .map(a -> String.format("%s @ ₹%s/%s (max %s per order)", a.offer().getProduct().getCode(),
                            plain(a.offer().getUnitPrice()), a.offer().getProduct().getUnitOfMeasure(),
                            plain(a.offer().getMaxSupplyQuantity())))
                    .collect(Collectors.joining("; ")) + ".";
            PurchaseOrder po = purchaseOrderService.createFromOffers(entry.getKey(), entry.getValue(), poNumber,
                    truncate(notes), salesOrderId);
            entry.getValue().forEach(a -> poByAllocation.put(a, po.getPoNumber()));
        }
        return poByAllocation;
    }

    private static String describe(Product product, Plan plan, Map<Allocation, String> poByAllocation,
                                   boolean someSuppliersSkipped) {
        String unit = product.getUnitOfMeasure().name();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Shortage of %s %s %s. ", plain(plan.shortage()), unit, product.getCode()));
        if (plan.allocations().isEmpty()) {
            sb.append(someSuppliersSkipped
                    ? "No other supplier in the catalog supplies this chemical."
                    : "No supplier in the catalog supplies this chemical.");
        } else {
            sb.append("Purchase orders placed: ");
            sb.append(plan.allocations().stream()
                    .map(a -> String.format("%s → %s %s %s @ ₹%s", poByAllocation.get(a),
                            a.offer().getSupplier().getSupplierCode(), plain(a.quantity()), unit, plain(a.offer().getUnitPrice())))
                    .collect(Collectors.joining("; ")));
            sb.append('.');
        }
        if (!plan.fullyCovered()) {
            String advice = product.getProductType() == ProductType.FINISHED
                    ? "it is made in the factory: add a recipe for it."
                    : plan.allocations().isEmpty()
                    ? "add this chemical to a supplier's catalog or buy it manually."
                    : "supplier capacity is not enough; arrange another supplier.";
            sb.append(String.format(" SHORTAGE NOT COVERED: %s %s — %s", plain(plan.uncovered()), unit, advice));
        }
        return sb.toString();
    }

    /** Purchase order notes hold at most 500 characters. */
    private static String truncate(String notes) {
        return notes.length() > 500 ? notes.substring(0, 499) + "…" : notes;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
