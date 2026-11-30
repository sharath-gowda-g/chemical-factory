package com.zs.customer.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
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
public class CustomerRequest {

    @NotBlank(message = "Customer code is required")
    private String customerCode;

    @NotBlank(message = "Customer name is required")
    private String name;

    private String gstNumber;

    /** GST state code, 2 digits (e.g. 29 = Karnataka). Optional: taken from the GSTIN when omitted. */
    @Pattern(regexp = "^[0-9]{2}$", message = "State code must be 2 digits, e.g. 29 for Karnataka")
    private String stateCode;

    @Email(message = "Invalid email format")
    private String email;

    private String phone;
    private String address;
}
