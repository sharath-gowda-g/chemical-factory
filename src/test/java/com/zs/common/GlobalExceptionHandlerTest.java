package com.zs.common;

import com.zs.common.exception.DuplicateResourceException;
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
    @DisplayName("Should handle generic Exception and return HTTP 500")
    void handleGeneral_returns500() {
        when(request.getRequestURI()).thenReturn("/api/v1/sales-orders");
        Exception ex = new RuntimeException("Unexpected database connectivity failure");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleGeneral(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getStatus()).isEqualTo(500);
        assertThat(response.getBody().getMessage()).contains("Unexpected database connectivity failure");
    }
}
