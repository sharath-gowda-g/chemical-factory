package com.zs.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterResponse {

    private String email;
    private String message;
    @Builder.Default
    private boolean otpSent = true;
    private Long expiresInSeconds;
}
