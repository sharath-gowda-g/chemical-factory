package com.zs.common.dto;

import com.zs.common.enums.UnitOfMeasure;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One line of a sales or purchase order: a chemical, a quantity and a unit price. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderLineRequest {

    @NotNull(message = "Product ID is required")
    private Long productId;

    @NotNull(message = "Ordered quantity is required")
    @Positive(message = "Ordered quantity must be greater than zero")
    private BigDecimal orderedQuantity;

    @NotNull(message = "Unit price is required")
    @Positive(message = "Unit price must be greater than zero")
    private BigDecimal unitPrice;

    /** Defaults to the product's unit of measure. */
    private UnitOfMeasure unit;
}
