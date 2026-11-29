package com.zs.costing.service;

import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
import com.zs.costing.dto.RealizedProfit;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.LotAllocation;
import com.zs.product.model.Product;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Costing engine: the single source of truth for cost of goods sold (COGS) and profit maths.
 * <ul>
 *   <li>{@link #computeProfit} projects the cost of fulfilling a quantity from current stock,
 *       tier by tier (released lots FIFO, then quarantine lots FIFO, then shortage replenishment).</li>
 *   <li>{@link #computeRealizedProfit} computes the actual cost of lots consumed at dispatch.</li>
 * </ul>
 * All amounts are exact {@link BigDecimal} arithmetic; ratios use 4 decimals with HALF_UP rounding.
 */
@Service
@RequiredArgsConstructor
public class ProfitCalculationService {

    static final String DEFAULT_CURRENCY = "INR";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final InventoryStockService inventoryStockService;

    /**
     * Projects multi-tier FIFO costing for a quantity of a product against current stock.
     */
    @Transactional(readOnly = true)
    public ProfitCalculationResponse computeProfit(Product product, BigDecimal orderedQuantity, BigDecimal unitSellPrice) {
        return computeProfit(product, orderedQuantity, unitSellPrice, inventoryStockService.getFifoLots(product.getId()));
    }

    /**
     * Projects multi-tier FIFO costing against a pre-loaded stock snapshot. Use this overload when
     * costing many orders at once so stock is loaded once per product rather than once per order.
     */
    public ProfitCalculationResponse computeProfit(Product product, BigDecimal orderedQuantity,
                                                  BigDecimal unitSellPrice, FifoLots stock) {
        BigDecimal prodCostPerUnit = product.productionCostOrZero();
        BigDecimal fallbackRawMatCost = product.fallbackRawMaterialCost();

        BigDecimal availableStock = stock.released().stream()
                .map(MaterialLot::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ProfitTier> tiers = new ArrayList<>();

        // 1. Released lots (FIFO)
        BigDecimal remainingToFulfill = processLots(stock.released(), orderedQuantity, unitSellPrice, prodCostPerUnit,
                fallbackRawMatCost, "Ready Stock", "Existing Released Warehouse Stock", tiers);

        // 2. Quarantine lots (FIFO)
        if (remainingToFulfill.compareTo(BigDecimal.ZERO) > 0) {
            remainingToFulfill = processLots(stock.quarantine(), remainingToFulfill, unitSellPrice, prodCostPerUnit,
                    fallbackRawMatCost, "Quarantine Stock", "Quarantine Bay (Awaiting Lab QC Release)", tiers);
        }

        // 3. Shortage replenishment tier
        BigDecimal shortageQuantity = remainingToFulfill.max(BigDecimal.ZERO);
        if (shortageQuantity.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal shortageTotalUnitCost = fallbackRawMatCost.add(prodCostPerUnit);
            BigDecimal tierRevenue = shortageQuantity.multiply(unitSellPrice);
            BigDecimal tierTotalCost = shortageQuantity.multiply(shortageTotalUnitCost);

            tiers.add(ProfitTier.builder()
                    .tierName("Shortage Replenishment")
                    .sourceDescription("Procurement PO @ ₹" + fallbackRawMatCost + " + Conversion @ ₹" + prodCostPerUnit)
                    .quantity(shortageQuantity)
                    .rawMaterialUnitCost(fallbackRawMatCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(shortageTotalUnitCost)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierRevenue.subtract(tierTotalCost))
                    .build());
        }

        BigDecimal totalRawMaterialCost = BigDecimal.ZERO;
        for (ProfitTier t : tiers) {
            totalRawMaterialCost = totalRawMaterialCost.add(t.getQuantity().multiply(t.getRawMaterialUnitCost()));
        }

        BigDecimal totalProductionCost = orderedQuantity.multiply(prodCostPerUnit);
        BigDecimal totalCogs = totalRawMaterialCost.add(totalProductionCost);
        BigDecimal totalRevenue = orderedQuantity.multiply(unitSellPrice);
        BigDecimal totalGrossProfit = totalRevenue.subtract(totalCogs);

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
                .blendedUnitCost(perUnit(totalCogs, orderedQuantity))
                .totalGrossProfit(totalGrossProfit)
                .profitMarginPercentage(marginPercent(totalGrossProfit, totalRevenue))
                .currency(DEFAULT_CURRENCY)
                .tiers(tiers)
                .build();
    }

    /**
     * Actual costing of a dispatched order from the lots it consumed.
     *
     * @param product         the product dispatched
     * @param orderedQuantity quantity dispatched (must be positive)
     * @param revenue         order revenue (quantity x selling price)
     * @param allocations     lots consumed and the quantity taken from each
     */
    public RealizedProfit computeRealizedProfit(Product product, BigDecimal orderedQuantity, BigDecimal revenue,
                                                List<LotAllocation> allocations) {
        BigDecimal fallbackRawMatCost = product.fallbackRawMaterialCost();
        BigDecimal materialCost = BigDecimal.ZERO;
        for (LotAllocation allocation : allocations) {
            materialCost = materialCost.add(allocation.quantity()
                    .multiply(allocation.lot().resolveRawMaterialUnitCost(fallbackRawMatCost)));
        }

        BigDecimal totalCost = materialCost.add(orderedQuantity.multiply(product.productionCostOrZero()));
        BigDecimal grossProfit = revenue.subtract(totalCost);

        return new RealizedProfit(
                totalCost,
                totalCost.divide(orderedQuantity, 4, RoundingMode.HALF_UP),
                grossProfit,
                marginPercent(grossProfit, revenue));
    }

    public static BigDecimal perUnit(BigDecimal total, BigDecimal quantity) {
        return quantity.compareTo(BigDecimal.ZERO) > 0
                ? total.divide(quantity, 4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
    }

    public static BigDecimal marginPercent(BigDecimal grossProfit, BigDecimal revenue) {
        return revenue.compareTo(BigDecimal.ZERO) > 0
                ? grossProfit.divide(revenue, 4, RoundingMode.HALF_UP).multiply(HUNDRED)
                : BigDecimal.ZERO;
    }

    private BigDecimal processLots(List<MaterialLot> lots, BigDecimal remaining, BigDecimal unitSellPrice,
                                   BigDecimal prodCostPerUnit, BigDecimal fallbackRawCost,
                                   String label, String sourceDesc, List<ProfitTier> tiers) {
        for (MaterialLot lot : lots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal lotAvailable = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
            if (lotAvailable.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            BigDecimal consumed = lotAvailable.min(remaining);
            BigDecimal lotRawMatCost = lot.resolveRawMaterialUnitCost(fallbackRawCost);
            BigDecimal lotTotalUnitCost = lotRawMatCost.add(prodCostPerUnit);
            BigDecimal tierRevenue = consumed.multiply(unitSellPrice);
            BigDecimal tierTotalCost = consumed.multiply(lotTotalUnitCost);

            tiers.add(ProfitTier.builder()
                    .tierName(label + " (" + lot.getLotNumber() + ")")
                    .sourceDescription(sourceDesc)
                    .quantity(consumed)
                    .rawMaterialUnitCost(lotRawMatCost)
                    .productionUnitCost(prodCostPerUnit)
                    .totalUnitCost(lotTotalUnitCost)
                    .totalCost(tierTotalCost)
                    .totalProfit(tierRevenue.subtract(tierTotalCost))
                    .build());

            remaining = remaining.subtract(consumed);
        }
        return remaining;
    }
}
