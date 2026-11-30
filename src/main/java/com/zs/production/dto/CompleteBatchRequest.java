package com.zs.production.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Records what a batch actually produced. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompleteBatchRequest {

    /** Good output obtained; 0 marks the batch FAILED (no lot is made). */
    @NotNull(message = "Actual output quantity is required")
    @PositiveOrZero(message = "Actual output cannot be negative")
    private BigDecimal actualQuantity;

    /** Shelf-life end of the output lot (optional). */
    @Future(message = "Expiry date must be in the future")
    private LocalDate expiryDate;
}
