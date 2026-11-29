package com.zs.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Editable product fields. The code and unit of measure are fixed once created, because orders,
 * lots and supplier catalogs refer to them.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductUpdateRequest {

    @NotBlank(message = "Product name is required")
    private String name;

    @NotNull @PositiveOrZero
    private BigDecimal rawMaterialCost;

    @NotNull @PositiveOrZero
    private BigDecimal productionCost;

    @NotNull @PositiveOrZero
    private BigDecimal standardCost;

    @NotNull @PositiveOrZero
    private BigDecimal benchmarkSellingPrice;

    @PositiveOrZero
    private BigDecimal safetyStockQuantity;

    private String rawMaterialsDescription;

    /** Inactive products cannot be ordered and are hidden from the customer catalog. */
    @NotNull(message = "active is required")
    private Boolean active;
}
