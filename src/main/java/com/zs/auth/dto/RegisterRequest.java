package com.zs.auth.dto;

import com.zs.common.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Public self-registration payload.
 * <p>
 * Deliberately carries no role: every self-registered account is a customer.
 * Staff accounts are provisioned by an administrator via {@code /api/v1/admin/users}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    @StrongPassword
    private String password;

    @NotBlank(message = "Full name is required")
    private String fullName;

    private String companyName;
}
