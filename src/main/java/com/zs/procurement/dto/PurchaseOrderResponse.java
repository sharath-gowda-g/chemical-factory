package com.zs.procurement.dto;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchaseOrderResponse {

    private Long id;
    private String poNumber;
    private String supplierCode;
    private String productCode;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private PurchaseOrderStatus status;
    private LocalDateTime createdAt;
}
