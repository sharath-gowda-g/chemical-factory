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
    private String orderNumber;
    private String customerCode;

    // Product & Deal Info
    private Long productId;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private BigDecimal orderedQuantity;
    private BigDecimal unitSellPrice;
    private String currency;

    // Stock vs Shortage Breakdown
    private BigDecimal availableStockQuantity;
    private BigDecimal shortageQuantity;

    // Financial KPIs
    private BigDecimal totalRevenue;
    private BigDecimal totalRawMaterialCost;
    private BigDecimal totalProductionCost;
    private BigDecimal totalCogs;
    private BigDecimal blendedUnitCost;
    private BigDecimal totalGrossProfit;
    private BigDecimal profitMarginPercentage;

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
        private String tierName;
        private String sourceDescription;
        private BigDecimal quantity;
        private BigDecimal rawMaterialUnitCost;
        private BigDecimal productionUnitCost;
        private BigDecimal totalUnitCost;
        private BigDecimal totalCost;
        private BigDecimal totalProfit;
    }
}
