package com.zs.production.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Plans a production batch of a product that has a recipe. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanBatchRequest {

    @NotNull(message = "Product is required")
    private Long productId;

    @NotNull(message = "Quantity is required")
    @Positive(message = "Quantity must be positive")
    private BigDecimal quantity;

    /** Defaults to today. */
    private LocalDate plannedDate;

    @Size(max = 500, message = "Notes must be at most 500 characters")
    private String notes;
}
