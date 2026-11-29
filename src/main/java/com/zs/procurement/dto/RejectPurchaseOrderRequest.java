package com.zs.procurement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The supplier declines a purchase order. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RejectPurchaseOrderRequest {

    @NotBlank(message = "A reason is required")
    @Size(max = 500, message = "Reason must be at most 500 characters")
    private String reason;
}
