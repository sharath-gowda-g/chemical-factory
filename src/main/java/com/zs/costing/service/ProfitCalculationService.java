package com.zs.costing.service;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.costing.dto.OrderProfitAnalysisResponse;
import com.zs.costing.dto.ProfitCalculationRequest;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitTierItem;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Core engine for multi-tier chemical cost of goods sold (COGS) and profit/loss calculations.
 * Computes exact tiered margins across existing warehouse ready stock (FIFO) and shortage replenishments.
 */
@Service
@RequiredArgsConstructor
public class ProfitCalculationService {

    private final ProductRepository productRepository;
    private final MaterialLotRepository materialLotRepository;
    private final SalesOrderRepository salesOrderRepository;

    /**
     * Simulates and calculates multi-tier profit and loss for a potential deal.
     *
     * @param request The profit calculation simulation request.
     * @return Detailed ProfitCalculationResponse with individual tier breakdowns and summary metrics.
     */
    @Transactional(readOnly = true)
    public ProfitCalculationResponse calculateProfit(ProfitCalculationRequest request) {
        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", request.getProductId()));

        return computeProfit(product, request.getOrderedQuantity(), request.getUnitSellPrice(),
                request.getShortageRawMaterialCost(), request.getProductionCostOverride(),
                request.getCurrency() != null ? request.getCurrency() : "INR");
    }

    /**
     * Analyzes profit & loss for an existing Sales Order in the system.
     *
     * @param salesOrderId The sales order database ID.
     * @return OrderProfitAnalysisResponse.
     */
    @Transactional(readOnly = true)
    public OrderProfitAnalysisResponse getProfitAnalysisBySalesOrder(Long salesOrderId) {
        SalesOrder order = salesOrderRepository.findById(salesOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", salesOrderId));

        ProfitCalculationResponse breakdown = computeProfit(order.getProduct(),
                order.getOrderedQuantity(), order.getUnitPrice(), null, null, order.getCurrency());

        return OrderProfitAnalysisResponse.builder()
                .salesOrderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .productCode(order.getProduct().getCode())
                .productName(order.getProduct().getName())
                .unit(order.getUnit())
                .orderedQuantity(order.getOrderedQuantity())
                .unitPrice(order.getUnitPrice())
                .totalAmount(order.getTotalAmount())
                .unitCost(order.getUnitCost())
                .totalCost(order.getTotalCost())
                .grossProfit(order.getGrossProfit())
                .profitMarginPercentage(order.getProfitMarginPercentage())
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .costBreakdown(breakdown)
                .build();
    }

    /**
     * Returns profit and loss analyses for all sales orders.
     *
     * @return List of OrderProfitAnalysisResponse.
     */
    @Transactional(readOnly = true)
    public List<OrderProfitAnalysisResponse> getAllOrderProfitAnalyses() {
        return salesOrderRepository.findAll().stream()
                .map(this::mapToAnalysisResponse)
                .collect(Collectors.toList());
    }

    private OrderProfitAnalysisResponse mapToAnalysisResponse(SalesOrder order) {
        ProfitCalculationResponse breakdown = computeProfit(order.getProduct(),
                order.getOrderedQuantity(), order.getUnitPrice(), null, null, order.getCurrency());

        return OrderProfitAnalysisResponse.builder()
                .salesOrderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .productCode(order.getProduct().getCode())
                .productName(order.getProduct().getName())
                .unit(order.getUnit())
                .orderedQuantity(order.getOrderedQuantity())
                .unitPrice(order.getUnitPrice())
                .totalAmount(order.getTotalAmount())
                .unitCost(order.getUnitCost())
                .totalCost(order.getTotalCost())
                .grossProfit(order.getGrossProfit())
                .profitMarginPercentage(order.getProfitMarginPercentage())
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .costBreakdown(breakdown)
                .build();
    }

    /**
     * Core computation algorithm implementing multi-tier FIFO lot allocation and shortage costing.
     */
    public ProfitCalculationResponse computeProfit(Product product, BigDecimal orderedQuantity,
                                                  BigDecimal unitSellPrice, BigDecimal shortageRawMaterialCost,
                                                  BigDecimal productionCostOverride, String currency) {

        BigDecimal prodCostPerUnit = productionCostOverride != null
                ? productionCostOverride
                : (product.getProductionCost() != null ? product.getProductionCost() : BigDecimal.ZERO);

        BigDecimal fallbackRawMatCost = (product.getRawMaterialCost() != null && product.getRawMaterialCost().compareTo(BigDecimal.ZERO) > 0)
                ? product.getRawMaterialCost()
                : (product.getStandardCost() != null ? product.getStandardCost().subtract(prodCostPerUnit).max(BigDecimal.ZERO) : BigDecimal.ZERO);

        BigDecimal shortageRawMatUnitCost = shortageRawMaterialCost != null
                ? shortageRawMaterialCost
                : fallbackRawMatCost;

        List<MaterialLot> releasedLots = materialLotRepository
                .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.RELEASED);

        BigDecimal availableStock = releasedLots.stream()
                .map(MaterialLot::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remainingToFulfill = orderedQuantity;
        BigDecimal totalRawMaterialCost = BigDecimal.ZERO;
        List<ProfitTierItem> tiers = new ArrayList<>();
        int tierIndex = 1;

        // 1. Process Released Lots (FIFO)
        for (MaterialLot lot : releasedLots) {
            if (remainingToFulfill.compareTo(BigDecimal.ZERO) <= 0) break;
            BigDecimal lotAvailable = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
            if (lotAvailable.compareTo(BigDecimal.ZERO) <= 0) continue;

            BigDecimal consumed = lotAvailable.min(remainingToFulfill);
            BigDecimal lotRawMatCost = resolveLotRawMaterialCost(lot, fallbackRawMatCost);
            BigDecimal lotTotalUnitCost = lotRawMatCost.add(prodCostPerUnit);

            BigDecimal tierRevenue = consumed.multiply(unitSellPrice);
            BigDecimal tierRawMatCost = consumed.multiply(lotRawMatCost);
            BigDecimal tierProdCost = consumed.multiply(prodCostPerUnit);
            BigDecimal tierTotalCost = tierRawMatCost.add(tierProdCost);
            BigDecimal tierProfit = tierRevenue.subtract(tierTotalCost);
            BigDecimal unitProfit = unitSellPrice.subtract(lotTotalUnitCost);
            BigDecimal tierMargin = tierRevenue.compareTo(BigDecimal.ZERO) > 0
                    ? tierProfit.divide(tierRevenue, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                    : BigDecimal.ZERO;

            tiers.add(ProfitTierItem.builder()
                    .tierName("Tier " + (tierIndex++) + " — Ready Stock (" + lot.getLotNumber() + ")")
                    .sourceDescription("Existing Released Warehouse Stock")
                    .quantity(consumed)
                    .unit(product.getUnitOfMeasure())
                    .rawMaterialUnitCost(lotRawMatCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(lotTotalUnitCost)
                    .unitSellPrice(unitSellPrice)
                    .unitProfit(unitProfit)
                    .totalRevenue(tierRevenue)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierProfit)
                    .marginPercentage(tierMargin)
                    .build());

            totalRawMaterialCost = totalRawMaterialCost.add(tierRawMatCost);
            remainingToFulfill = remainingToFulfill.subtract(consumed);
        }

        // 2. Process Quarantine Lots (FIFO)
        if (remainingToFulfill.compareTo(BigDecimal.ZERO) > 0) {
            List<MaterialLot> quarantineLots = materialLotRepository
                    .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.QUARANTINE);

            for (MaterialLot lot : quarantineLots) {
                if (remainingToFulfill.compareTo(BigDecimal.ZERO) <= 0) break;
                BigDecimal lotAvailable = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
                if (lotAvailable.compareTo(BigDecimal.ZERO) <= 0) continue;

                BigDecimal consumed = lotAvailable.min(remainingToFulfill);
                BigDecimal lotRawMatCost = resolveLotRawMaterialCost(lot, fallbackRawMatCost);
                BigDecimal lotTotalUnitCost = lotRawMatCost.add(prodCostPerUnit);

                BigDecimal tierRevenue = consumed.multiply(unitSellPrice);
                BigDecimal tierRawMatCost = consumed.multiply(lotRawMatCost);
                BigDecimal tierProdCost = consumed.multiply(prodCostPerUnit);
                BigDecimal tierTotalCost = tierRawMatCost.add(tierProdCost);
                BigDecimal tierProfit = tierRevenue.subtract(tierTotalCost);
                BigDecimal unitProfit = unitSellPrice.subtract(lotTotalUnitCost);
                BigDecimal tierMargin = tierRevenue.compareTo(BigDecimal.ZERO) > 0
                        ? tierProfit.divide(tierRevenue, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                        : BigDecimal.ZERO;

                tiers.add(ProfitTierItem.builder()
                        .tierName("Tier " + (tierIndex++) + " — Quarantine Stock (" + lot.getLotNumber() + ")")
                        .sourceDescription("Quarantine Bay (Awaiting Lab QC Release)")
                        .quantity(consumed)
                        .unit(product.getUnitOfMeasure())
                        .rawMaterialUnitCost(lotRawMatCost)
                        .productionUnitCost(prodCostPerUnit)
                        .totalUnitCost(lotTotalUnitCost)
                        .unitSellPrice(unitSellPrice)
                        .unitProfit(unitProfit)
                        .totalRevenue(tierRevenue)
                        .totalCost(tierTotalCost)
                        .totalProfit(tierProfit)
                        .marginPercentage(tierMargin)
                        .build());

                totalRawMaterialCost = totalRawMaterialCost.add(tierRawMatCost);
                remainingToFulfill = remainingToFulfill.subtract(consumed);
            }
        }

        // 3. Process Shortage Replenishment Tier
        BigDecimal shortageQuantity = remainingToFulfill.max(BigDecimal.ZERO);
        if (shortageQuantity.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal shortageTotalUnitCost = shortageRawMatUnitCost.add(prodCostPerUnit);
            BigDecimal tierRevenue = shortageQuantity.multiply(unitSellPrice);
            BigDecimal tierRawMatCost = shortageQuantity.multiply(shortageRawMatUnitCost);
            BigDecimal tierProdCost = shortageQuantity.multiply(prodCostPerUnit);
            BigDecimal tierTotalCost = tierRawMatCost.add(tierProdCost);
            BigDecimal tierProfit = tierRevenue.subtract(tierTotalCost);
            BigDecimal unitProfit = unitSellPrice.subtract(shortageTotalUnitCost);
            BigDecimal tierMargin = tierRevenue.compareTo(BigDecimal.ZERO) > 0
                    ? tierProfit.divide(tierRevenue, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                    : BigDecimal.ZERO;

            tiers.add(ProfitTierItem.builder()
                    .tierName("Tier " + (tierIndex) + " — Shortage Replenishment")
                    .sourceDescription("Procurement PO @ " + currency + " " + shortageRawMatUnitCost + " + Reactor Conversion @ " + currency + " " + prodCostPerUnit)
                    .quantity(shortageQuantity)
                    .unit(product.getUnitOfMeasure())
                    .rawMaterialUnitCost(shortageRawMatUnitCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(shortageTotalUnitCost)
                    .unitSellPrice(unitSellPrice)
                    .unitProfit(unitProfit)
                    .totalRevenue(tierRevenue)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierProfit)
                    .marginPercentage(tierMargin)
                    .build());

            totalRawMaterialCost = totalRawMaterialCost.add(tierRawMatCost);
        }

        BigDecimal totalProductionCost = orderedQuantity.multiply(prodCostPerUnit);
        BigDecimal totalCogs = totalRawMaterialCost.add(totalProductionCost);
        BigDecimal totalRevenue = orderedQuantity.multiply(unitSellPrice);
        BigDecimal totalGrossProfit = totalRevenue.subtract(totalCogs);
        BigDecimal blendedUnitCost = orderedQuantity.compareTo(BigDecimal.ZERO) > 0
                ? totalCogs.divide(orderedQuantity, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal profitMarginPercentage = totalRevenue.compareTo(BigDecimal.ZERO) > 0
                ? totalGrossProfit.divide(totalRevenue, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                : BigDecimal.ZERO;

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tiers.size(); i++) {
            ProfitTierItem t = tiers.get(i);
            if (i > 0) sb.append(" + ");
            sb.append(String.format("%s %s @ %s %s/unit (Cost: %s %s/unit, Unit Profit: %s %s/unit -> Profit: %s %s)",
                    t.getQuantity().stripTrailingZeros().toPlainString(),
                    t.getUnit() != null ? t.getUnit().name() : "",
                    currency,
                    t.getUnitSellPrice().setScale(2, RoundingMode.HALF_UP),
                    currency,
                    t.getTotalUnitCost().setScale(2, RoundingMode.HALF_UP),
                    currency,
                    t.getUnitProfit().setScale(2, RoundingMode.HALF_UP),
                    currency,
                    t.getTotalProfit().setScale(2, RoundingMode.HALF_UP)
            ));
        }
        sb.append(String.format(" = Total Net Profit: %s %s (Margin: %s%%)",
                currency, totalGrossProfit.setScale(2, RoundingMode.HALF_UP),
                profitMarginPercentage.setScale(1, RoundingMode.HALF_UP)));

        return ProfitCalculationResponse.builder()
                .productId(product.getId())
                .productCode(product.getCode())
                .productName(product.getName())
                .unit(product.getUnitOfMeasure())
                .orderedQuantity(orderedQuantity)
                .unitSellPrice(unitSellPrice)
                .availableStockQuantity(availableStock)
                .shortageQuantity(shortageQuantity)
                .totalRevenue(totalRevenue)
                .totalRawMaterialCost(totalRawMaterialCost)
                .totalProductionCost(totalProductionCost)
                .totalCogs(totalCogs)
                .blendedUnitCost(blendedUnitCost)
                .totalGrossProfit(totalGrossProfit)
                .profitMarginPercentage(profitMarginPercentage)
                .currency(currency)
                .tiers(tiers)
                .summaryBreakdown(sb.toString())
                .build();
    }

    private BigDecimal resolveLotRawMaterialCost(MaterialLot lot, BigDecimal fallback) {
        if (lot.getUnitCost() != null) {
            return lot.getUnitCost();
        }
        if (lot.getPurchaseOrder() != null && lot.getPurchaseOrder().getUnitPrice() != null) {
            return lot.getPurchaseOrder().getUnitPrice();
        }
        return fallback;
    }
}
