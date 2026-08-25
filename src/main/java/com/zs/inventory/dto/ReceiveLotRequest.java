package com.zs.inventory.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReceiveLotRequest {

    @NotNull(message = "Purchase Order ID is required")
    private Long purchaseOrderId;

    private String supplierLotNumber;
}
