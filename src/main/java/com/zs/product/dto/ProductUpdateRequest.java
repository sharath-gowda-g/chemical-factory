package com.zs.product.dto;

import com.zs.common.enums.ProductType;
import jakarta.validation.constraints.Pattern;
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

    /** RAW_MATERIAL, FINISHED or BOTH; unchanged when omitted. */
    private ProductType productType;

    /** HSN code for GST invoices (4 to 8 digits); unchanged when omitted. */
    @Pattern(regexp = "^([0-9]{4,8})?$", message = "HSN code must be 4 to 8 digits")
    private String hsnCode;

    /** GST rate in percent (0, 0.25, 3, 5, 12, 18, 28); unchanged when omitted. */
    private BigDecimal gstRate;

    /** Inactive products cannot be ordered and are hidden from the customer catalog. */
    @NotNull(message = "active is required")
    private Boolean active;
}
