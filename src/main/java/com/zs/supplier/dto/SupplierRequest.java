package com.zs.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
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
public class SupplierRequest {

    @NotBlank(message = "Supplier code is required")
    private String supplierCode;

    @NotBlank(message = "Supplier name is required")
    private String name;

    @Email(message = "Invalid email format")
    private String email;

    private String phone;
    private String address;

    @PositiveOrZero(message = "Rating score must be positive or zero")
    @Builder.Default
    private BigDecimal ratingScore = new BigDecimal("5.00");

    @PositiveOrZero(message = "Payment terms days must be positive or zero")
    @Builder.Default
    private Integer paymentTermsDays = 30;

    @Builder.Default
    private Boolean isApproved = true;
}
