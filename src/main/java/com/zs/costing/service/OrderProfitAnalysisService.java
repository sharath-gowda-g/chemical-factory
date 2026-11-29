package com.zs.costing.service;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Profit &amp; loss analysis of sales orders (the costing ledger).
 * <ul>
 *   <li>Open orders show the live projection from {@link ProfitCalculationService}.</li>
 *   <li>Delivered orders show the realized figures stored at dispatch, broken down by consumed lot.</li>
 * </ul>
 * Listing loads stock once per product rather than once per order.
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
        Long productId = order.getProduct().getId();
        if (order.getStatus() == SalesOrderStatus.DELIVERED) {
            List<MaterialLot> lots = inventoryStockService.getAllLotsByProduct(Set.of(productId))
                    .getOrDefault(productId, List.of());
            return analyseDelivered(order, lots);
        }
        return analyseOpen(order, inventoryStockService.getFifoLots(productId));
    }

    @Transactional(readOnly = true)
    public List<ProfitCalculationResponse> getAllOrderProfitAnalyses() {
        List<SalesOrder> orders = salesOrderService.getAllSalesOrderEntities();

        Set<Long> deliveredProducts = productIds(orders, true);
        Set<Long> openProducts = productIds(orders, false);
        Map<Long, List<MaterialLot>> lotsByProduct = inventoryStockService.getAllLotsByProduct(deliveredProducts);
        Map<Long, FifoLots> stockByProduct = inventoryStockService.getFifoLots(openProducts);

        return orders.stream()
                .map(order -> {
                    Long productId = order.getProduct().getId();
                    return order.getStatus() == SalesOrderStatus.DELIVERED
                            ? analyseDelivered(order, lotsByProduct.getOrDefault(productId, List.of()))
                            : analyseOpen(order, stockByProduct.getOrDefault(productId, FifoLots.EMPTY));
                })
                .collect(Collectors.toList());
    }

    private static Set<Long> productIds(List<SalesOrder> orders, boolean delivered) {
        return orders.stream()
                .filter(o -> (o.getStatus() == SalesOrderStatus.DELIVERED) == delivered)
                .map(o -> o.getProduct().getId())
                .collect(Collectors.toSet());
    }

    private ProfitCalculationResponse analyseOpen(SalesOrder order, FifoLots stock) {
        ProfitCalculationResponse response = profitCalculationService.computeProfit(
                order.getProduct(), order.getOrderedQuantity(), order.getUnitPrice(), stock);
        response.setSalesOrderId(order.getId());
        response.setOrderNumber(order.getOrderNumber());
        response.setCustomerCode(order.getCustomer().getCustomerCode());
        return response;
    }

    /**
     * Breaks a delivered order down by the lots it consumed (lots tagged with its order number),
     * using the realized totals stored on the order at dispatch.
     */
    private ProfitCalculationResponse analyseDelivered(SalesOrder order, List<MaterialLot> productLots) {
        Product product = order.getProduct();
        BigDecimal prodCostPerUnit = product.productionCostOrZero();
        BigDecimal fallbackRawMatCost = product.fallbackRawMaterialCost();

        List<MaterialLot> matchingLots = productLots.stream()
                .filter(l -> l.getLocation() != null && l.getLocation().contains(order.getOrderNumber()))
                .collect(Collectors.toList());

        List<ProfitTier> tiers = new ArrayList<>();
        BigDecimal remainingToAllocate = order.getOrderedQuantity();
        BigDecimal totalRawMatCost = BigDecimal.ZERO;

        for (MaterialLot lot : matchingLots) {
            if (remainingToAllocate.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal lotCapacity = (lot.getPurchaseOrder() != null && lot.getPurchaseOrder().getOrderedQuantity() != null)
                    ? lot.getPurchaseOrder().getOrderedQuantity()
                    : (lot.getQuantity() != null && lot.getQuantity().compareTo(BigDecimal.ZERO) > 0 ? lot.getQuantity() : remainingToAllocate);
            BigDecimal allocated = lotCapacity.min(remainingToAllocate);
            if (allocated.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            BigDecimal rawCost = lot.resolveRawMaterialUnitCost(fallbackRawMatCost);
            BigDecimal unitCost = rawCost.add(prodCostPerUnit);
            BigDecimal tierCost = allocated.multiply(unitCost);

            tiers.add(ProfitTier.builder()
                    .tierName("Fulfilled Lot (" + lot.getLotNumber() + ")")
                    .sourceDescription("Dispatched Stock: Raw ₹" + rawCost + " + Production ₹" + prodCostPerUnit)
                    .quantity(allocated)
                    .rawMaterialUnitCost(rawCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(unitCost)
                    .totalCost(tierCost)
                    .totalProfit(allocated.multiply(order.getUnitPrice()).subtract(tierCost))
                    .build());

            totalRawMatCost = totalRawMatCost.add(allocated.multiply(rawCost));
            remainingToAllocate = remainingToAllocate.subtract(allocated);
        }

        if (remainingToAllocate.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal unitCost = fallbackRawMatCost.add(prodCostPerUnit);
            BigDecimal tierCost = remainingToAllocate.multiply(unitCost);

            tiers.add(ProfitTier.builder()
                    .tierName("Warehouse Ready Stock")
                    .sourceDescription("Dispatched Warehouse Lot for " + order.getOrderNumber())
                    .quantity(remainingToAllocate)
                    .rawMaterialUnitCost(fallbackRawMatCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(unitCost)
                    .totalCost(tierCost)
                    .totalProfit(remainingToAllocate.multiply(order.getUnitPrice()).subtract(tierCost))
                    .build());

            totalRawMatCost = totalRawMatCost.add(remainingToAllocate.multiply(fallbackRawMatCost));
        }

        BigDecimal totalProductionCost = order.getOrderedQuantity().multiply(prodCostPerUnit);
        BigDecimal totalCogs = order.getTotalCost() != null ? order.getTotalCost() : totalRawMatCost.add(totalProductionCost);
        BigDecimal grossProfit = order.getGrossProfit() != null ? order.getGrossProfit() : order.getTotalAmount().subtract(totalCogs);
        BigDecimal marginPct = order.getProfitMarginPercentage() != null
                ? order.getProfitMarginPercentage()
                : ProfitCalculationService.marginPercent(grossProfit, order.getTotalAmount());

        return ProfitCalculationResponse.builder()
                .salesOrderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .productId(product.getId())
                .productCode(product.getCode())
                .productName(product.getName())
                .unit(product.getUnitOfMeasure())
                .orderedQuantity(order.getOrderedQuantity())
                .unitSellPrice(order.getUnitPrice())
                .availableStockQuantity(order.getOrderedQuantity())
                .shortageQuantity(BigDecimal.ZERO)
                .totalRevenue(order.getTotalAmount())
                .totalRawMaterialCost(totalRawMatCost)
                .totalProductionCost(totalProductionCost)
                .totalCogs(totalCogs)
                .blendedUnitCost(order.getUnitCost() != null
                        ? order.getUnitCost()
                        : ProfitCalculationService.perUnit(totalCogs, order.getOrderedQuantity()))
                .totalGrossProfit(grossProfit)
                .profitMarginPercentage(marginPct)
                .currency(order.getCurrency() != null ? order.getCurrency() : ProfitCalculationService.DEFAULT_CURRENCY)
                .tiers(tiers)
                .build();
    }
}
