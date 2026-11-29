package com.zs.product.controller;

import com.zs.product.dto.ProductUpdateRequest;
import org.springframework.web.bind.annotation.PutMapping;
import com.zs.common.response.ApiResponse;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for managing chemical products and raw material master data.
 */
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Tag(name = "Product Management", description = "Operations for chemical master data, raw materials, and catalog")
public class ProductController {

    private final ProductService productService;

    /**
     * Creates a new chemical product or raw material.
     *
     * @param request Product creation payload with attributes and safety parameters.
     * @return ApiResponse containing the created ProductResponse.
     */
    @PostMapping
    @Operation(summary = "Create a new chemical product or raw material")
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(@Valid @RequestBody ProductRequest request) {
        ProductResponse response = productService.createProduct(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Product created successfully"), HttpStatus.CREATED);
    }

    /**
     * Retrieves a single product by its unique database ID.
     *
     * @param id The product ID.
     * @return ApiResponse containing the ProductResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get product by ID")
    public ResponseEntity<ApiResponse<ProductResponse>> getProductById(@PathVariable Long id) {
        ProductResponse response = productService.getProductById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Retrieves a product by its unique product SKU code.
     *
     * @param code The unique product code (e.g. CHEM-HCL-01).
     * @return ApiResponse containing the ProductResponse.
     */
    @GetMapping("/code/{code}")
    @Operation(summary = "Get product by unique product code")
    public ResponseEntity<ApiResponse<ProductResponse>> getProductByCode(@PathVariable String code) {
        ProductResponse response = productService.getProductByCode(code);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists all products and raw materials in the system.
     *
     * @return ApiResponse containing the list of ProductResponse.
     */
    @GetMapping
    @Operation(summary = "List all products and raw materials")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getAllProducts() {
        List<ProductResponse> response = productService.getAllProducts();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a product (code and unit of measure cannot change); set active=false to stop selling it")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(@PathVariable Long id,
                                                                      @Valid @RequestBody ProductUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(productService.updateProduct(id, request), "Product updated"));
    }
}
