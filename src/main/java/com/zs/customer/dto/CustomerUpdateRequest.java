package com.zs.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Editable customer fields; the customer code is fixed. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerUpdateRequest {

    @NotBlank(message = "Customer name is required")
    private String name;

    private String gstNumber;

    @Email(message = "Invalid email format")
    private String email;

    private String phone;

    private String address;

    /** Inactive customers cannot place new orders. */
    @NotNull(message = "active is required")
    private Boolean active;
}
