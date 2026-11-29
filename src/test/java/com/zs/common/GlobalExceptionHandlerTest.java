package com.zs.common;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import org.springframework.security.authentication.BadCredentialsException;
import com.zs.common.exception.GlobalExceptionHandler;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.common.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    @Mock
    private HttpServletRequest request;

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
    }

    @Test
    @DisplayName("Should handle ResourceNotFoundException and return HTTP 404")
    void handleNotFound_returns404() {
        when(request.getRequestURI()).thenReturn("/api/v1/products/100");
        ResourceNotFoundException ex = new ResourceNotFoundException("Product", "id", 100L);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleNotFound(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(404);
        assertThat(response.getBody().getMessage()).contains("Product not found");
        assertThat(response.getBody().getPath()).isEqualTo("/api/v1/products/100");
    }

    @Test
    @DisplayName("Should handle DuplicateResourceException and return HTTP 409")
    void handleDuplicate_returns409() {
        when(request.getRequestURI()).thenReturn("/api/v1/products");
        DuplicateResourceException ex = new DuplicateResourceException("Product", "code", "CHEM-HCL-37");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleDuplicate(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getStatus()).isEqualTo(409);
        assertThat(response.getBody().getMessage()).contains("Product already exists");
    }

    @Test
    @DisplayName("Should handle generic Exception with HTTP 500 without leaking internal details")
    void handleGeneral_returns500_withoutInternalDetails() {
        when(request.getRequestURI()).thenReturn("/api/v1/sales-orders");
        Exception ex = new RuntimeException("Unexpected database connectivity failure");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleGeneral(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getStatus()).isEqualTo(500);
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).doesNotContain("database");
    }

    @Test
    @DisplayName("Should map business rule violations to HTTP 409 with the rule message")
    void handleBusinessRule_returns409() {
        when(request.getRequestURI()).thenReturn("/api/v1/sales-orders/1/deliver");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleBusinessRule(
                new BusinessRuleViolationException("Sales order SO-1 is already delivered."), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getMessage()).isEqualTo("Sales order SO-1 is already delivered.");
    }

    @Test
    @DisplayName("Should map invalid client input to HTTP 400")
    void handleInvalidRequest_returns400() {
        when(request.getRequestURI()).thenReturn("/api/v1/auth/verify-otp");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleInvalidRequest(
                new InvalidRequestException("Invalid verification code."), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid verification code.");
    }

    @Test
    @DisplayName("Should map authentication failures to HTTP 401 with a generic message")
    void handleAuthentication_returns401Generic() {
        when(request.getRequestURI()).thenReturn("/api/v1/auth/login");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAuthentication(
                new BadCredentialsException("Bad credentials for admin@x.com"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid email or password.");
    }
}
