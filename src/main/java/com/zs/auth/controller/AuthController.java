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

    @PostMapping("/forgot-password")
    @Operation(summary = "Email a password reset code (same response whether or not the account exists)")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(null, authService.requestPasswordReset(request)));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password with the emailed reset code; signs out all sessions")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.ok(null, "Password has been reset. Please sign in."));
    }

    @PostMapping("/logout")
    @Operation(summary = "Sign out everywhere: revokes every token issued to the current user")
    public ResponseEntity<ApiResponse<Void>> logout(Authentication authentication) {
        authService.logout(authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok(null, "Signed out."));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change the current user's password; returns a new token (other sessions are signed out)")
    public ResponseEntity<ApiResponse<AuthResponse>> changePassword(Authentication authentication,
                                                                    @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(authService.changePassword(authentication.getName(), request),
                "Password changed."));
    }
}
