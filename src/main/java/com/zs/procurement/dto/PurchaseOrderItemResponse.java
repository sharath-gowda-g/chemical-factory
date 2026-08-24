package com.zs.procurement.dto;

import com.zs.common.enums.UnitOfMeasure;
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
public class PurchaseOrderItemResponse {

    private Long id;
    private Long productId;
    private String productCode;
    private String productName;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal totalPrice;
    private String notes;
}
