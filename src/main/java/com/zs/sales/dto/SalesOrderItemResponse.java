package com.zs.sales.dto;

import com.zs.common.enums.OrderItemStatus;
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
public class SalesOrderItemResponse {

    private Long id;
    private Long productId;
    private String productCode;
    private String productName;
    private BigDecimal orderedQuantity;
    private BigDecimal allocatedQuantity;
    private BigDecimal dispatchedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal totalPrice;
    private OrderItemStatus status;
    private String notes;
}
