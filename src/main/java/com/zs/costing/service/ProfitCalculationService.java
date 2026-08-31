package com.zs.costing.service;

import com.zs.common.enums.LotStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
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

    private static final String DEFAULT_CURRENCY = "INR";

    private final ProductRepository productRepository;
    private final MaterialLotRepository materialLotRepository;
    private final SalesOrderRepository salesOrderRepository;

    /**
     * Analyzes profit & loss for an existing Sales Order in the system.
     *
     * @param salesOrderId The sales order database ID.
     * @return ProfitCalculationResponse with sales order metadata and tier breakdown.
     */
    @Transactional(readOnly = true)
    public ProfitCalculationResponse getProfitAnalysisBySalesOrder(Long salesOrderId) {
        SalesOrder order = salesOrderRepository.findById(salesOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", salesOrderId));

        return mapToOrderProfitResponse(order);
    }

    /**
     * Returns profit and loss analyses for all sales orders.
     *
     * @return List of ProfitCalculationResponse.
     */
    @Transactional(readOnly = true)
    public List<ProfitCalculationResponse> getAllOrderProfitAnalyses() {
        return salesOrderRepository.findAll().stream()
                .map(this::mapToOrderProfitResponse)
                .collect(Collectors.toList());
    }

    private ProfitCalculationResponse mapToOrderProfitResponse(SalesOrder order) {
        Product product = order.getProduct();
        BigDecimal prodCostPerUnit = product.getProductionCost() != null ? product.getProductionCost() : BigDecimal.ZERO;
        BigDecimal fallbackRawMatCost = (product.getRawMaterialCost() != null && product.getRawMaterialCost().compareTo(BigDecimal.ZERO) > 0)
                ? product.getRawMaterialCost()
                : (product.getStandardCost() != null ? product.getStandardCost().subtract(prodCostPerUnit).max(BigDecimal.ZERO) : BigDecimal.ZERO);

        if (order.getStatus() == com.zs.common.enums.SalesOrderStatus.DELIVERED) {
            List<MaterialLot> matchingLots = materialLotRepository.findByProductId(product.getId()).stream()
                    .filter(l -> l.getLocation() != null && l.getLocation().contains(order.getOrderNumber()))
                    .collect(Collectors.toList());

            List<ProfitTier> tiers = new ArrayList<>();
            BigDecimal remainingToAllocate = order.getOrderedQuantity();
            BigDecimal totalRawMatCost = BigDecimal.ZERO;

            for (MaterialLot lot : matchingLots) {
                if (remainingToAllocate.compareTo(BigDecimal.ZERO) <= 0) break;
                BigDecimal lotCapacity = (lot.getPurchaseOrder() != null && lot.getPurchaseOrder().getOrderedQuantity() != null)
                        ? lot.getPurchaseOrder().getOrderedQuantity()
                        : (lot.getQuantity() != null && lot.getQuantity().compareTo(BigDecimal.ZERO) > 0 ? lot.getQuantity() : remainingToAllocate);
                BigDecimal allocated = lotCapacity.min(remainingToAllocate);
                if (allocated.compareTo(BigDecimal.ZERO) <= 0) continue;

                BigDecimal rawCost = resolveLotRawMaterialCost(lot, fallbackRawMatCost);
                BigDecimal unitCost = rawCost.add(prodCostPerUnit);
                BigDecimal tierRev = allocated.multiply(order.getUnitPrice());
                BigDecimal tierCost = allocated.multiply(unitCost);
                BigDecimal tierProfit = tierRev.subtract(tierCost);

                tiers.add(ProfitTier.builder()
                        .tierName("Fulfilled Lot (" + lot.getLotNumber() + ")")
                        .sourceDescription("Dispatched Stock: Raw ₹" + rawCost + " + Production ₹" + prodCostPerUnit)
                        .quantity(allocated)
                        .rawMaterialUnitCost(rawCost)
                        .productionUnitCost(prodCostPerUnit)
                        .totalUnitCost(unitCost)
                        .totalCost(tierCost)
                        .totalProfit(tierProfit)
                        .build());

                totalRawMatCost = totalRawMatCost.add(allocated.multiply(rawCost));
                remainingToAllocate = remainingToAllocate.subtract(allocated);
            }

            if (remainingToAllocate.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal rawCost = fallbackRawMatCost;
                BigDecimal unitCost = rawCost.add(prodCostPerUnit);
                BigDecimal tierRev = remainingToAllocate.multiply(order.getUnitPrice());
                BigDecimal tierCost = remainingToAllocate.multiply(unitCost);
                BigDecimal tierProfit = tierRev.subtract(tierCost);

                tiers.add(ProfitTier.builder()
                        .tierName("Warehouse Ready Stock")
                        .sourceDescription("Dispatched Warehouse Lot for " + order.getOrderNumber())
                        .quantity(remainingToAllocate)
                        .rawMaterialUnitCost(rawCost)
                        .productionUnitCost(prodCostPerUnit)
                        .totalUnitCost(unitCost)
                        .totalCost(tierCost)
                        .totalProfit(tierProfit)
                        .build());

                totalRawMatCost = totalRawMatCost.add(remainingToAllocate.multiply(rawCost));
            }

            BigDecimal totalCogs = order.getTotalCost() != null ? order.getTotalCost() : totalRawMatCost.add(order.getOrderedQuantity().multiply(prodCostPerUnit));
            BigDecimal grossProfit = order.getGrossProfit() != null ? order.getGrossProfit() : order.getTotalAmount().subtract(totalCogs);
            BigDecimal marginPct = order.getProfitMarginPercentage() != null ? order.getProfitMarginPercentage() :
                    (order.getTotalAmount().compareTo(BigDecimal.ZERO) > 0 ? grossProfit.divide(order.getTotalAmount(), 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)) : BigDecimal.ZERO);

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
                    .totalProductionCost(order.getOrderedQuantity().multiply(prodCostPerUnit))
                    .totalCogs(totalCogs)
                    .blendedUnitCost(order.getUnitCost() != null ? order.getUnitCost() : totalCogs.divide(order.getOrderedQuantity(), 4, RoundingMode.HALF_UP))
                    .totalGrossProfit(grossProfit)
                    .profitMarginPercentage(marginPct)
                    .currency(order.getCurrency() != null ? order.getCurrency() : DEFAULT_CURRENCY)
                    .tiers(tiers)
                    .build();
        }

        ProfitCalculationResponse response = computeProfit(product,
                order.getOrderedQuantity(), order.getUnitPrice());

        response.setSalesOrderId(order.getId());
        response.setOrderNumber(order.getOrderNumber());
        response.setCustomerCode(order.getCustomer().getCustomerCode());
        return response;
    }

    /**
     * Core computation algorithm implementing multi-tier FIFO lot allocation and shortage costing.
     */
    public ProfitCalculationResponse computeProfit(Product product, BigDecimal orderedQuantity,
                                                  BigDecimal unitSellPrice) {

        BigDecimal prodCostPerUnit = product.getProductionCost() != null
                ? product.getProductionCost()
                : BigDecimal.ZERO;

        BigDecimal fallbackRawMatCost = (product.getRawMaterialCost() != null && product.getRawMaterialCost().compareTo(BigDecimal.ZERO) > 0)
                ? product.getRawMaterialCost()
                : (product.getStandardCost() != null ? product.getStandardCost().subtract(prodCostPerUnit).max(BigDecimal.ZERO) : BigDecimal.ZERO);

        BigDecimal shortageRawMatUnitCost = fallbackRawMatCost;

        List<MaterialLot> releasedLots = materialLotRepository
                .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.RELEASED);

        BigDecimal availableStock = releasedLots.stream()
                .map(MaterialLot::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remainingToFulfill = orderedQuantity;
        BigDecimal totalRawMaterialCost = BigDecimal.ZERO;
        List<ProfitTier> tiers = new ArrayList<>();

        // 1. Process Released Lots (FIFO)
        remainingToFulfill = processLots(releasedLots, remainingToFulfill, unitSellPrice, prodCostPerUnit,
                fallbackRawMatCost, "Ready Stock", "Existing Released Warehouse Stock", tiers);

        // 2. Process Quarantine Lots (FIFO)
        if (remainingToFulfill.compareTo(BigDecimal.ZERO) > 0) {
            List<MaterialLot> quarantineLots = materialLotRepository
                    .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.QUARANTINE);

            remainingToFulfill = processLots(quarantineLots, remainingToFulfill, unitSellPrice, prodCostPerUnit,
                    fallbackRawMatCost, "Quarantine Stock", "Quarantine Bay (Awaiting Lab QC Release)", tiers);
        }

        // 3. Process Shortage Replenishment Tier
        BigDecimal shortageQuantity = remainingToFulfill.max(BigDecimal.ZERO);
        if (shortageQuantity.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal shortageTotalUnitCost = shortageRawMatUnitCost.add(prodCostPerUnit);
            BigDecimal tierRevenue = shortageQuantity.multiply(unitSellPrice);
            BigDecimal tierTotalCost = shortageQuantity.multiply(shortageTotalUnitCost);
            BigDecimal tierProfit = tierRevenue.subtract(tierTotalCost);

            tiers.add(ProfitTier.builder()
                    .tierName("Shortage Replenishment")
                    .sourceDescription("Procurement PO @ ₹" + shortageRawMatUnitCost + " + Conversion @ ₹" + prodCostPerUnit)
                    .quantity(shortageQuantity)
                    .rawMaterialUnitCost(shortageRawMatUnitCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(shortageTotalUnitCost)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierProfit)
                    .build());
        }

        for (ProfitTier t : tiers) {
            totalRawMaterialCost = totalRawMaterialCost.add(t.getQuantity().multiply(t.getRawMaterialUnitCost()));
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
                .currency(DEFAULT_CURRENCY)
                .tiers(tiers)
                .build();
    }

    private BigDecimal processLots(List<MaterialLot> lots, BigDecimal remaining, BigDecimal unitSellPrice,
                                   BigDecimal prodCostPerUnit, BigDecimal fallbackRawCost,
                                   String label, String sourceDesc, List<ProfitTier> tiers) {
        for (MaterialLot lot : lots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) break;
            BigDecimal lotAvailable = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
            if (lotAvailable.compareTo(BigDecimal.ZERO) <= 0) continue;

            BigDecimal consumed = lotAvailable.min(remaining);
            BigDecimal lotRawMatCost = resolveLotRawMaterialCost(lot, fallbackRawCost);
            BigDecimal lotTotalUnitCost = lotRawMatCost.add(prodCostPerUnit);

            BigDecimal tierRevenue = consumed.multiply(unitSellPrice);
            BigDecimal tierTotalCost = consumed.multiply(lotTotalUnitCost);
            BigDecimal tierProfit = tierRevenue.subtract(tierTotalCost);

            tiers.add(ProfitTier.builder()
                    .tierName(label + " (" + lot.getLotNumber() + ")")
                    .sourceDescription(sourceDesc)
                    .quantity(consumed)
                    .rawMaterialUnitCost(lotRawMatCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(lotTotalUnitCost)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierProfit)
                    .build());

            remaining = remaining.subtract(consumed);
        }
        return remaining;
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
