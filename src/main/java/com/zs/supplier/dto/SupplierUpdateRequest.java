package com.zs.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Editable supplier fields; the supplier code is fixed. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierUpdateRequest {

    @NotBlank(message = "Supplier name is required")
    private String name;

    @Email(message = "Invalid email format")
    private String email;

    private String phone;

    private String address;

    @PositiveOrZero(message = "Distance must be zero or more")
    private BigDecimal distanceKm;

    /** Inactive suppliers are skipped by automatic sourcing and cannot receive purchase orders. */
    @NotNull(message = "active is required")
    private Boolean active;
}
