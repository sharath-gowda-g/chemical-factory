package com.zs.auth;

import com.zs.auth.controller.AuthController;
import com.zs.auth.dto.*;
import com.zs.auth.enums.Role;
import com.zs.auth.service.AuthService;
import com.zs.common.response.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private AuthResponse authResponse;
    private LoginRequest loginRequest;
    private RegisterRequest registerRequest;
    private RegisterResponse registerResponse;
    private VerifyOtpRequest verifyOtpRequest;

    @BeforeEach
    void setUp() {
        authResponse = AuthResponse.builder()
                .accessToken("jwt.token.test")
                .tokenType("Bearer")
                .userId(1L)
                .email("admin@chemicalfactory.com")
                .role("ROLE_MANUFACTURER")
                .fullName("Factory Admin")
                .build();

        registerResponse = RegisterResponse.builder()
                .email("admin@chemicalfactory.com")
                .message("OTP sent")
                .otpSent(true)
                .expiresInSeconds(300L)
                .build();

        loginRequest = LoginRequest.builder()
                .email("admin@chemicalfactory.com")
                .password("Admin@1234")
                .build();

        registerRequest = RegisterRequest.builder()
                .email("admin@chemicalfactory.com")
                .password("Admin@1234")
                .fullName("Factory Admin")
                .role(Role.ROLE_MANUFACTURER)
                .build();

        verifyOtpRequest = VerifyOtpRequest.builder()
                .email("admin@chemicalfactory.com")
                .otpCode("582914")
                .build();
    }

    @Test
    @DisplayName("Should login and return 200 with JWT response")
    void login_returns200() {
        when(authService.login(loginRequest)).thenReturn(authResponse);

        ResponseEntity<ApiResponse<AuthResponse>> response = authController.login(loginRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getAccessToken()).isEqualTo("jwt.token.test");
    }

    @Test
    @DisplayName("Should register and return 201 with RegisterResponse")
    void register_returns201() {
        when(authService.register(registerRequest)).thenReturn(registerResponse);

        ResponseEntity<ApiResponse<RegisterResponse>> response = authController.register(registerRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getEmail()).isEqualTo("admin@chemicalfactory.com");
    }

    @Test
    @DisplayName("Should verify OTP and return 200 with JWT AuthResponse")
    void verifyOtp_returns200() {
        when(authService.verifyRegistrationOtp(verifyOtpRequest)).thenReturn(authResponse);

        ResponseEntity<ApiResponse<AuthResponse>> response = authController.verifyOtp(verifyOtpRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getAccessToken()).isEqualTo("jwt.token.test");
    }
}
