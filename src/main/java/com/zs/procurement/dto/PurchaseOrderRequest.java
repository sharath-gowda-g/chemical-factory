package com.zs.procurement.dto;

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
public class PurchaseOrderRequest {

    @NotBlank(message = "PO number is required")
    private String poNumber;

    @NotNull(message = "Supplier ID is required")
    private Long supplierId;

    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;

    @Builder.Default
    private String currency = "USD";

    private String approvedBy;
    private String notes;

    @NotEmpty(message = "Purchase order must contain at least one line item")
    @Valid
    private List<PurchaseOrderItemRequest> items;
}
