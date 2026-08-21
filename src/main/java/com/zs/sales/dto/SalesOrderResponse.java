package com.zs.sales.dto;

import com.zs.common.enums.SalesOrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesOrderResponse {

    private Long id;
    private String orderNumber;
    private Long customerId;
    private String customerCode;
    private String customerName;
    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;
    private SalesOrderStatus status;
    private BigDecimal totalAmount;
    private String currency;
    private String shippingAddress;
    private String paymentTerms;
    private String specialInstructions;
    private List<SalesOrderItemResponse> items;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
