package com.zs.production.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** Defines (or replaces) the recipe of a finished product. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeRequest {

    /** How much finished product the ingredient quantities make (in the product's unit). */
    @NotNull(message = "Output quantity is required")
    @Positive(message = "Output quantity must be positive")
    private BigDecimal outputQuantity;

    @Size(max = 500, message = "Notes must be at most 500 characters")
    private String notes;

    @NotEmpty(message = "A recipe needs at least one raw material")
    @Valid
    private List<Ingredient> ingredients;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Ingredient {
        @NotNull(message = "Ingredient product is required")
        private Long productId;

        /** In the ingredient's own unit of measure. */
        @NotNull(message = "Ingredient quantity is required")
        @Positive(message = "Ingredient quantity must be positive")
        private BigDecimal quantity;
    }
}
