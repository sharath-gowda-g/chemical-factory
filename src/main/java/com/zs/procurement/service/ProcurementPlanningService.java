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
import com.zs.sales.service.SalesOrderService;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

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
        // Serialize sourcing per chemical: two simultaneous orders must not both order the same gap.
        Product product = productService.lockProductForUpdate(order.getProduct().getId());

        BigDecimal netShortage = netShortage(product.getId());
        SourcingOutcome outcome;
        if (netShortage.compareTo(BigDecimal.ZERO) <= 0) {
            outcome = new SourcingOutcome(BigDecimal.ZERO, List.of(), BigDecimal.ZERO,
                    String.format("No purchase needed: stock and open purchase orders cover all open demand for %s.", product.getCode()));
        } else {
            Plan plan = SourcingPlanner.plan(supplierService.getOfferEntitiesForProduct(product.getId()), netShortage);
            List<String> placed = placePurchaseOrders(order, plan);
            outcome = new SourcingOutcome(netShortage, placed, plan.uncovered(), describe(product, plan, placed));
        }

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

    private List<String> placePurchaseOrders(SalesOrder order, Plan plan) {
        List<String> placed = new ArrayList<>();
        int sequence = 1;
        for (Allocation allocation : plan.allocations()) {
            String poNumber = String.format("PO-AUTO-%d-%d", order.getId(), sequence++);
            String notes = String.format("Auto-placed for sales order %s: supplier offer @ ₹%s/%s (max %s per order).",
                    order.getOrderNumber(), plain(allocation.offer().getUnitPrice()),
                    allocation.offer().getProduct().getUnitOfMeasure(), plain(allocation.offer().getMaxSupplyQuantity()));
            PurchaseOrder po = purchaseOrderService.createFromOffer(allocation.offer(), allocation.quantity(), poNumber, notes);
            placed.add(po.getPoNumber());
        }
        return placed;
    }

    private static String describe(Product product, Plan plan, List<String> placed) {
        String unit = product.getUnitOfMeasure().name();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Shortage of %s %s %s. ", plain(plan.shortage()), unit, product.getCode()));
        if (placed.isEmpty()) {
            sb.append("No supplier in the catalog supplies this chemical.");
        } else {
            sb.append("Purchase orders placed: ");
            for (int i = 0; i < placed.size(); i++) {
                Allocation a = plan.allocations().get(i);
                if (i > 0) {
                    sb.append("; ");
                }
                sb.append(String.format("%s → %s %s %s @ ₹%s",
                        placed.get(i), a.offer().getSupplier().getSupplierCode(), plain(a.quantity()), unit,
                        plain(a.offer().getUnitPrice())));
            }
            sb.append('.');
        }
        if (!plan.fullyCovered()) {
            String advice = placed.isEmpty()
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
