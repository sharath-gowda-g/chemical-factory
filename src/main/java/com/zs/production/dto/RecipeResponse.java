package com.zs.production.dto;

import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A recipe with its current material cost: each ingredient at its best supplier price (or its own
 * raw material cost when no supplier lists it).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecipeResponse {

    private Long productId;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private BigDecimal outputQuantity;
    private String notes;
    private List<Ingredient> ingredients;
    /** Material cost of one recipe run (makes outputQuantity). */
    private BigDecimal materialCostPerRun;
    /** Material cost per unit of output: used as the product's raw material cost. */
    private BigDecimal materialCostPerUnit;
    private LocalDateTime updatedAt;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Ingredient {
        private Integer lineNumber;
        private Long productId;
        private String productCode;
        private String productName;
        private UnitOfMeasure unit;
        private BigDecimal quantity;
        private BigDecimal unitCost;
        /** Where unitCost comes from: SUPPLIER (best catalog price) or PRODUCT (its raw material cost). */
        private String costSource;
        private BigDecimal lineCost;
    }
}
