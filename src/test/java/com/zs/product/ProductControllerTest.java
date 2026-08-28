package com.zs.product;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.response.ApiResponse;
import com.zs.product.controller.ProductController;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductControllerTest {

    @Mock
    private ProductService productService;

    @InjectMocks
    private ProductController productController;

    private ProductResponse productResponse;
    private ProductRequest productRequest;

    @BeforeEach
    void setUp() {
        productResponse = ProductResponse.builder()
                .id(1L)
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(new BigDecimal("500.00"))
                .standardCost(new BigDecimal("15.50"))
                .isActive(true)
                .build();

        productRequest = ProductRequest.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(new BigDecimal("500.00"))
                .standardCost(new BigDecimal("15.50"))
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when creating a product")
    void createProduct_returns201() {
        when(productService.createProduct(productRequest)).thenReturn(productResponse);

        ResponseEntity<ApiResponse<ProductResponse>> response = productController.createProduct(productRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isTrue();
        assertThat(response.getBody().getData().getCode()).isEqualTo("CHEM-HCL-37");
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting product by ID")
    void getProductById_returns200() {
        when(productService.getProductById(1L)).thenReturn(productResponse);

        ResponseEntity<ApiResponse<ProductResponse>> response = productController.getProductById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting product by code")
    void getProductByCode_returns200() {
        when(productService.getProductByCode("CHEM-HCL-37")).thenReturn(productResponse);

        ResponseEntity<ApiResponse<ProductResponse>> response = productController.getProductByCode("CHEM-HCL-37");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getCode()).isEqualTo("CHEM-HCL-37");
    }

    @Test
    @DisplayName("Should return HTTP 200 when listing all products")
    void getAllProducts_returns200() {
        when(productService.getAllProducts()).thenReturn(List.of(productResponse));

        ResponseEntity<ApiResponse<List<ProductResponse>>> response = productController.getAllProducts();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
    }
}
