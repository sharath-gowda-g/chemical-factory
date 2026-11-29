package com.zs.procurement.dto;

import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** The supplier accepts a purchase order and commits to a delivery date. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AcceptPurchaseOrderRequest {

    @NotNull(message = "A delivery date is required")
    @FutureOrPresent(message = "The delivery date cannot be in the past")
    private LocalDate deliveryDate;

    @Size(max = 500, message = "Note must be at most 500 characters")
    private String note;
}
