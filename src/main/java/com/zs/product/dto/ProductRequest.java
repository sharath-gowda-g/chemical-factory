package com.zs.product.dto;

import com.zs.common.enums.UnitOfMeasure;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductRequest {

    @NotBlank(message = "Product code is required")
    private String code;

    @NotBlank(message = "Product name is required")
    private String name;

    private String casNumber;

    @Builder.Default
    private UnitOfMeasure unitOfMeasure = UnitOfMeasure.LITER;

    @PositiveOrZero(message = "Safety stock must be positive or zero")
    @Builder.Default
    private BigDecimal safetyStockQuantity = BigDecimal.ZERO;

    @PositiveOrZero(message = "Standard cost must be positive or zero")
    @Builder.Default
    private BigDecimal standardCost = BigDecimal.ZERO;
}
