package com.zs.supplier.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Adds a chemical to a supplier's catalog, or updates its price and capacity.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierProductRequest {

    @NotNull(message = "Unit price is required")
    @Positive(message = "Unit price must be greater than zero")
    private BigDecimal unitPrice;

    @NotNull(message = "Maximum supply quantity is required")
    @Positive(message = "Maximum supply quantity must be greater than zero")
    private BigDecimal maxSupplyQuantity;
}
