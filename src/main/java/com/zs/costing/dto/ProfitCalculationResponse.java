package com.zs.costing.dto;

import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Multi-tier profit & loss calculation response for simulations and sales order analysis.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfitCalculationResponse {

    // Sales Order metadata (populated when analyzing an existing order)
    private Long salesOrderId;

    /** Line number within the order, for per-line analyses inside {@link #lines}. */
    private Integer lineNumber;

    /**
     * Per-line analyses of the order (each with its own tiers). The top-level product fields and
     * tiers are filled only when the order has exactly one line; totals are always the order's.
     */
    private List<ProfitCalculationResponse> lines;
    private String orderNumber;
    private String customerCode;

    // Product & Deal Info
    private Long productId;//Product database ID
    private String productCode;//Product SKU or unique identifier
    private String productName;//Product descriptive name
    private UnitOfMeasure unit;//Unit of measure for the product (e.g., KG, LITER, PIECE)
    private BigDecimal orderedQuantity;//Quantity of product ordered by the customer
    private BigDecimal unitSellPrice;//Selling price per unit for the product
    @Builder.Default
    private String currency = "INR";

    // Stock vs Shortage Breakdown
    private BigDecimal availableStockQuantity;//Quantity of product available in stock for fulfilling the order.
    private BigDecimal shortageQuantity;//Quantity of product that is short and needs to be replenished or backordered.

    // Financial KPIs
    private BigDecimal totalRevenue;//Total sales revenue for the order.
    private BigDecimal totalRawMaterialCost;//Total cost of raw materials used.
    private BigDecimal totalProductionCost;//Total production costs incurred.
    private BigDecimal totalCogs;//Cost of Goods Sold (Raw Material + Production).
    private BigDecimal blendedUnitCost;//True weighted landed cost per unit (Total COGS/Quantity).
    private BigDecimal totalGrossProfit;//Revenue - COGS.
    private BigDecimal profitMarginPercentage;//(Net Gross Profit / Revenue) * 100

    // Multi-tier FIFO Breakdown
    private List<ProfitTier> tiers;

    /**
     * Individual lot or shortage replenishment tier in the multi-lot profit calculation.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProfitTier {
        private String tierName;//E.g., "Stock Lot #123", "Supplier Batch #456", "Backorder Replenishment"
        private String sourceDescription;//E.g., "Stock Lot #123", "Supplier Batch #456", "Backorder Replenishment"
        private BigDecimal quantity;//Quantity of product fulfilled from this tier
        private BigDecimal rawMaterialUnitCost;//Cost of raw material per unit for this tier
        private BigDecimal productionUnitCost;//Cost of production per unit for this tier
        private BigDecimal totalUnitCost;//Sum of raw material and production unit costs
        private BigDecimal totalCost;//Total cost for this tier (quantity * totalUnitCost)
        private BigDecimal totalProfit;//Gross profit contributed by this tier
    }
}
