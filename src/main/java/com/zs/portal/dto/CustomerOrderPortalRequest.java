package com.zs.portal.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Request DTO submitted by customers through the self-service B2B Customer Portal.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerOrderPortalRequest {

    @NotBlank(message = "Company name is required")
    private String companyName;

    @NotBlank(message = "GST number is required")
    private String gstNumber;

    @NotBlank(message = "Corporate email is required")
    @Email(message = "Invalid email address format")
    private String email;

    private String phone;
    private String deliveryAddress;

    @NotNull(message = "Chemical product selection is required")
    private Long productId;

    @NotNull(message = "Order quantity is required")
    @DecimalMin(value = "0.01", message = "Order quantity must be greater than zero")
    private BigDecimal quantity;

    private String notes;
}
