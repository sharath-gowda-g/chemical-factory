package com.zs.customer.dto;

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
public class CustomerRequest {

    @NotBlank(message = "Customer code is required")
    private String customerCode;

    @NotBlank(message = "Customer name is required")
    private String name;

    @Email(message = "Invalid email format")
    private String email;

    private String phone;
    private String address;

    @PositiveOrZero(message = "Credit limit must be positive or zero")
    @Builder.Default
    private BigDecimal creditLimit = BigDecimal.ZERO;

    @PositiveOrZero(message = "Payment terms days must be positive or zero")
    @Builder.Default
    private Integer paymentTermsDays = 30;
}
