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

    @Builder.Default
    private UnitOfMeasure unitOfMeasure = UnitOfMeasure.LITER;

    @PositiveOrZero(message = "Safety stock must be positive or zero")
    @Builder.Default
    private BigDecimal safetyStockQuantity = BigDecimal.ZERO;

    @PositiveOrZero(message = "Raw material cost must be positive or zero")
    @Builder.Default
    private BigDecimal rawMaterialCost = BigDecimal.ZERO;

    @PositiveOrZero(message = "Production cost must be positive or zero")
    @Builder.Default
    private BigDecimal productionCost = BigDecimal.ZERO;

    @PositiveOrZero(message = "Standard cost must be positive or zero")
    @Builder.Default
    private BigDecimal standardCost = BigDecimal.ZERO;

    @PositiveOrZero(message = "Benchmark selling price must be positive or zero")
    @Builder.Default
    private BigDecimal benchmarkSellingPrice = BigDecimal.ZERO;

    private String rawMaterialsDescription;
}
