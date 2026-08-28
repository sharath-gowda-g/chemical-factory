package com.zs.costing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Request payload to simulate and calculate profit & loss for a potential customer order,
 * including multi-tier FIFO warehouse lot cost and shortage procurement costing.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfitCalculationRequest {

    @NotNull(message = "Product ID is required")
    private Long productId;

    @NotNull(message = "Ordered quantity is required")
    @DecimalMin(value = "0.01", message = "Ordered quantity must be greater than 0")
    private BigDecimal orderedQuantity;

    @NotNull(message = "Unit selling price is required")
    @DecimalMin(value = "0.01", message = "Unit selling price must be greater than 0")
    private BigDecimal unitSellPrice;

    /**
     * Optional raw material cost per unit for shortage quantity (e.g. ₹5.00/L when supplier charges more).
     * If not provided, defaults to product's standard raw material cost.
     */
    private BigDecimal shortageRawMaterialCost;

    /**
     * Optional reactor production cost per unit.
     * If not provided, defaults to product's production cost.
     */
    private BigDecimal productionCostOverride;

    @Builder.Default
    private String currency = "INR";
}
