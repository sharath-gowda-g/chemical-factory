package com.zs.inventory.dto;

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
public class GoodsReceiptRequest {

    @NotBlank(message = "GRN number is required")
    private String grnNumber;

    @NotNull(message = "Purchase Order ID is required")
    private Long purchaseOrderId;

    private LocalDate receiptDate;
    private String receivedBy;
    private String notes;

    @NotEmpty(message = "Goods receipt must contain at least one received item")
    @Valid
    private List<GoodsReceiptItemRequest> items;
}
