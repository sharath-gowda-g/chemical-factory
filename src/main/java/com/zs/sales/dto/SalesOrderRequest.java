package com.zs.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesOrderRequest {

    @NotBlank(message = "Order number is required")
    private String orderNumber;

    @NotNull(message = "Customer ID is required")
    private Long customerId;

    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;

    @Builder.Default
    private String currency = "USD";

    private String shippingAddress;
    private String paymentTerms;
    private String specialInstructions;

    @NotEmpty(message = "Sales order must contain at least one line item")
    @Valid
    private List<SalesOrderItemRequest> items;
}
