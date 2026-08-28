package com.zs.costing.dto;

import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Represents a single pricing tier in the multi-lot / shortage profit calculation.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfitTierItem {

    private String tierName;
    private String sourceDescription;
    private BigDecimal quantity;
    private UnitOfMeasure unit;
    private BigDecimal rawMaterialUnitCost;
    private BigDecimal productionUnitCost;
    private BigDecimal totalUnitCost;
    private BigDecimal unitSellPrice;
    private BigDecimal unitProfit;
    private BigDecimal totalRevenue;
    private BigDecimal totalCost;
    private BigDecimal totalProfit;
    private BigDecimal marginPercentage;
}
