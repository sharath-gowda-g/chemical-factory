package com.zs.costing.service;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
import com.zs.inventory.model.LotAllocationEntry;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Profit &amp; loss analysis of sales orders (the costing ledger), line by line.
 * <ul>
 *   <li>Open orders show the live projection from {@link ProfitCalculationService}.</li>
 *   <li>Delivered orders show the realized cost, broken down by the exact lot allocations recorded
 *       at dispatch.</li>
 * </ul>
 * Listing loads stock and allocations once for all orders rather than once per order.
 */
@Service
@RequiredArgsConstructor
public class OrderProfitAnalysisService {

    private final SalesOrderService salesOrderService;
    private final ProfitCalculationService profitCalculationService;
    private final InventoryStockService inventoryStockService;

    @Transactional(readOnly = true)
    public ProfitCalculationResponse getProfitAnalysisBySalesOrder(Long salesOrderId) {
        SalesOrder order = salesOrderService.getSalesOrderEntity(salesOrderId);
        return analyse(order, loadContext(List.of(order)));
    }

    @Transactional(readOnly = true)
    public List<ProfitCalculationResponse> getAllOrderProfitAnalyses() {
        List<SalesOrder> orders = salesOrderService.getAllSalesOrderEntities();
        Context context = loadContext(orders);
        return orders.stream().map(o -> analyse(o, context)).collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ loading

    /** Stock for open orders' products and allocations for delivered orders' lines, in bulk. */
    private record Context(Map<Long, FifoLots> stock, Map<Long, List<LotAllocationEntry>> allocations) {
    }

    private Context loadContext(List<SalesOrder> orders) {
        Set<Long> openProducts = orders.stream()
                .filter(o -> o.getStatus() != SalesOrderStatus.DELIVERED)
                .flatMap(o -> o.getLines().stream())
                .map(l -> l.getProduct().getId())
                .collect(Collectors.toSet());
        Set<Long> deliveredLines = orders.stream()
                .filter(o -> o.getStatus() == SalesOrderStatus.DELIVERED)
                .flatMap(o -> o.getLines().stream())
                .map(SalesOrderLine::getId)
                .collect(Collectors.toSet());
        return new Context(inventoryStockService.getFifoLots(openProducts),
                inventoryStockService.getAllocationsForOrderLines(deliveredLines));
    }

    // ------------------------------------------------------------------ analysis

    private ProfitCalculationResponse analyse(SalesOrder order, Context context) {
        boolean delivered = order.getStatus() == SalesOrderStatus.DELIVERED;
        List<ProfitCalculationResponse> lines = new ArrayList<>();
        for (SalesOrderLine line : order.getLines()) {
            ProfitCalculationResponse analysis = delivered
                    ? analyseDeliveredLine(order, line, context.allocations().getOrDefault(line.getId(), List.of()))
                    : profitCalculationService.computeProfit(line.getProduct(), line.getOrderedQuantity(), line.getUnitPrice(),
                            context.stock().getOrDefault(line.getProduct().getId(), FifoLots.EMPTY));
            analysis.setLineNumber(line.getLineNumber());
            analysis.setSalesOrderId(order.getId());
            analysis.setOrderNumber(order.getOrderNumber());
            analysis.setCustomerCode(order.getCustomer().getCustomerCode());
            lines.add(analysis);
        }
        return combine(order, lines);
    }

    /** Order-level totals over the lines; single-line orders also carry the line's product fields and tiers. */
    private static ProfitCalculationResponse combine(SalesOrder order, List<ProfitCalculationResponse> lines) {
        BigDecimal revenue = sum(lines, ProfitCalculationResponse::getTotalRevenue);
        BigDecimal rawMaterial = sum(lines, ProfitCalculationResponse::getTotalRawMaterialCost);
        BigDecimal production = sum(lines, ProfitCalculationResponse::getTotalProductionCost);
        BigDecimal cogs = sum(lines, ProfitCalculationResponse::getTotalCogs);
        BigDecimal profit = revenue.subtract(cogs);

        ProfitCalculationResponse.ProfitCalculationResponseBuilder builder = ProfitCalculationResponse.builder()
                .salesOrderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .currency(order.getCurrency() != null ? order.getCurrency() : ProfitCalculationService.DEFAULT_CURRENCY)
                .totalRevenue(revenue)
                .totalRawMaterialCost(rawMaterial)
                .totalProductionCost(production)
                .totalCogs(cogs)
                .totalGrossProfit(profit)
                .profitMarginPercentage(ProfitCalculationService.marginPercent(profit, revenue))
                .lines(lines);

        if (lines.size() == 1) {
            ProfitCalculationResponse only = lines.get(0);
            builder.productId(only.getProductId())
                    .productCode(only.getProductCode())
                    .productName(only.getProductName())
                    .unit(only.getUnit())
                    .orderedQuantity(only.getOrderedQuantity())
                    .unitSellPrice(only.getUnitSellPrice())
                    .availableStockQuantity(only.getAvailableStockQuantity())
                    .shortageQuantity(only.getShortageQuantity())
                    .blendedUnitCost(only.getBlendedUnitCost())
                    .totalGrossProfit(only.getTotalGrossProfit())
                    .profitMarginPercentage(only.getProfitMarginPercentage())
                    .tiers(only.getTiers());
        }
        return builder.build();
    }

    /**
     * Realized cost of a delivered line, broken down by the lots it actually consumed. Lines delivered
     * before allocations were recorded (and not recoverable at migration) fall back to one tier at the
     * product's fallback raw material cost; their stored totals remain authoritative.
     */
    private static ProfitCalculationResponse analyseDeliveredLine(SalesOrder order, SalesOrderLine line,
                                                                 List<LotAllocationEntry> allocations) {
        Product product = line.getProduct();
        BigDecimal prodCostPerUnit = product.productionCostOrZero();
        BigDecimal fallbackRawMatCost = product.fallbackRawMaterialCost();

        List<ProfitTier> tiers = new ArrayList<>();
        BigDecimal totalRawMatCost = BigDecimal.ZERO;
        BigDecimal allocated = BigDecimal.ZERO;
        for (LotAllocationEntry allocation : allocations) {
            tiers.add(tier("Fulfilled Lot (" + allocation.getMaterialLot().getLotNumber() + ")",
                    "Dispatched Stock: Raw ₹" + allocation.getUnitCost() + " + Production ₹" + prodCostPerUnit,
                    allocation.getQuantity(), allocation.getUnitCost(), prodCostPerUnit, line.getUnitPrice()));
            totalRawMatCost = totalRawMatCost.add(allocation.getQuantity().multiply(allocation.getUnitCost()));
            allocated = allocated.add(allocation.getQuantity());
        }
        BigDecimal unallocated = line.getOrderedQuantity().subtract(allocated);
        if (unallocated.compareTo(BigDecimal.ZERO) > 0) {
            tiers.add(tier("Warehouse Ready Stock", "Dispatched Warehouse Lot for " + order.getOrderNumber(),
                    unallocated, fallbackRawMatCost, prodCostPerUnit, line.getUnitPrice()));
            totalRawMatCost = totalRawMatCost.add(unallocated.multiply(fallbackRawMatCost));
        }

        BigDecimal totalProductionCost = line.getOrderedQuantity().multiply(prodCostPerUnit);
        BigDecimal totalCogs = line.getLineCost() != null ? line.getLineCost() : totalRawMatCost.add(totalProductionCost);
        BigDecimal grossProfit = line.getLineAmount().subtract(totalCogs);

        return ProfitCalculationResponse.builder()
                .productId(product.getId())
                .productCode(product.getCode())
                .productName(product.getName())
                .unit(product.getUnitOfMeasure())
                .orderedQuantity(line.getOrderedQuantity())
                .unitSellPrice(line.getUnitPrice())
                .availableStockQuantity(line.getOrderedQuantity())
                .shortageQuantity(BigDecimal.ZERO)
                .totalRevenue(line.getLineAmount())
                .totalRawMaterialCost(totalRawMatCost)
                .totalProductionCost(totalProductionCost)
                .totalCogs(totalCogs)
                .blendedUnitCost(line.getUnitCost() != null
                        ? line.getUnitCost()
                        : ProfitCalculationService.perUnit(totalCogs, line.getOrderedQuantity()))
                .totalGrossProfit(grossProfit)
                .profitMarginPercentage(ProfitCalculationService.marginPercent(grossProfit, line.getLineAmount()))
                .currency(order.getCurrency() != null ? order.getCurrency() : ProfitCalculationService.DEFAULT_CURRENCY)
                .tiers(tiers)
                .build();
    }

    private static ProfitTier tier(String name, String source, BigDecimal quantity, BigDecimal rawCost,
                                   BigDecimal prodCost, BigDecimal sellPrice) {
        BigDecimal unitCost = rawCost.add(prodCost);
        BigDecimal cost = quantity.multiply(unitCost);
        return ProfitTier.builder()
                .tierName(name)
                .sourceDescription(source)
                .quantity(quantity)
                .rawMaterialUnitCost(rawCost)
                .productionUnitCost(prodCost)
                .totalUnitCost(unitCost)
                .totalCost(cost)
                .totalProfit(quantity.multiply(sellPrice).subtract(cost))
                .build();
    }

    private static BigDecimal sum(List<ProfitCalculationResponse> lines,
                                  Function<ProfitCalculationResponse, BigDecimal> field) {
        return lines.stream().map(field).map(v -> v != null ? v : BigDecimal.ZERO).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
