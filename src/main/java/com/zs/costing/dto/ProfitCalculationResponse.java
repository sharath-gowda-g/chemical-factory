package com.zs.costing.dto;

import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Detailed response containing the multi-tier profit and loss breakdown.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfitCalculationResponse {

    private Long productId;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private BigDecimal orderedQuantity;
    private BigDecimal unitSellPrice;
    private BigDecimal availableStockQuantity;
    private BigDecimal shortageQuantity;

    private BigDecimal totalRevenue;
    private BigDecimal totalRawMaterialCost;
    private BigDecimal totalProductionCost;
    private BigDecimal totalCogs;
    private BigDecimal blendedUnitCost;
    private BigDecimal totalGrossProfit;
    private BigDecimal profitMarginPercentage;
    private String currency;

    private List<ProfitTierItem> tiers;
    private String summaryBreakdown;
}
