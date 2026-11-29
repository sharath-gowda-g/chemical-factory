package com.zs.auth.dto;

import com.zs.common.validation.StrongPassword;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** An administrator setting a temporary password for a user. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminPasswordResetRequest {

    @StrongPassword
    private String newPassword;
}
