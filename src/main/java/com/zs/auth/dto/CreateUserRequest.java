package com.zs.auth.dto;

import com.zs.auth.enums.Role;
import com.zs.common.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Administrator payload for provisioning an account with an explicit role
 * (e.g. a factory operator, another administrator, or a supplier portal login).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateUserRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    @StrongPassword
    private String password;

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotNull(message = "Role is required")
    private Role role;

    private String companyName;

    /** Required for ROLE_SUPPLIER (the supplier company the login belongs to); must be empty otherwise. */
    private Long supplierId;
}
