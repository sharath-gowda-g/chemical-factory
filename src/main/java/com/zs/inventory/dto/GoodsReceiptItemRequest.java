package com.zs.inventory.dto;

import com.zs.common.enums.UnitOfMeasure;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
public class GoodsReceiptItemRequest {

    @NotNull(message = "Product ID is required")
    private Long productId;

    @NotNull(message = "Received quantity is required")
    @Positive(message = "Received quantity must be greater than zero")
    private BigDecimal quantity;

    private String supplierLotNumber;
    private UnitOfMeasure unit;
}
