package com.zs.auth.controller;

import com.zs.auth.dto.*;
import com.zs.auth.service.AuthService;
import com.zs.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication & JWT", description = "Endpoints for user registration, email OTP verification, login, and JWT session management")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Register a new user account and dispatch 6-digit OTP verification code")
    public ResponseEntity<ApiResponse<RegisterResponse>> register(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, response.getMessage()));
    }

    @PostMapping("/verify-otp")
    @Operation(summary = "Verify 6-digit email OTP, activate account, and obtain JWT token")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyOtp(@Valid @RequestBody VerifyOtpRequest request) {
        AuthResponse response = authService.verifyRegistrationOtp(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Email verified and account activated successfully"));
    }

    @PostMapping("/resend-otp")
    @Operation(summary = "Resend a fresh 6-digit OTP code to the user's email")
    public ResponseEntity<ApiResponse<RegisterResponse>> resendOtp(@Valid @RequestBody SendOtpRequest request) {
        RegisterResponse response = authService.resendRegistrationOtp(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "A fresh verification code has been dispatched to your email."));
    }

    @PostMapping("/login")
    @Operation(summary = "Login with email & password to obtain JWT access token")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user profile from JWT token")
    public ResponseEntity<ApiResponse<AuthResponse>> getCurrentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Unauthenticated"));
        }
        AuthResponse response = authService.getCurrentUser(authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
