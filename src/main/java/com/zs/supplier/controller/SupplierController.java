package com.zs.supplier.controller;

import com.zs.common.response.ApiResponse;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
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
 * REST controller for managing approved vendor and supplier records.
 */
@RestController
@RequestMapping("/api/v1/suppliers")
@RequiredArgsConstructor
@Tag(name = "Supplier Management", description = "Operations for supplier onboarding, vendor approval, and evaluation")
public class SupplierController {

    private final SupplierService supplierService;

    /**
     * Creates a new chemical supplier / raw material vendor.
     *
     * @param request Supplier creation payload.
     * @return ApiResponse containing the created SupplierResponse.
     */
    @PostMapping
    @Operation(summary = "Create a new supplier")
    public ResponseEntity<ApiResponse<SupplierResponse>> createSupplier(@Valid @RequestBody SupplierRequest request) {
        SupplierResponse response = supplierService.createSupplier(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Supplier created successfully"), HttpStatus.CREATED);
    }

    /**
     * Retrieves a supplier by database ID.
     *
     * @param id The supplier ID.
     * @return ApiResponse containing the SupplierResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get supplier by ID")
    public ResponseEntity<ApiResponse<SupplierResponse>> getSupplierById(@PathVariable Long id) {
        SupplierResponse response = supplierService.getSupplierById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Retrieves a supplier by unique code.
     *
     * @param supplierCode The supplier code string (e.g. SUPP-BASF).
     * @return ApiResponse containing the SupplierResponse.
     */
    @GetMapping("/code/{supplierCode}")
    @Operation(summary = "Get supplier by supplier code")
    public ResponseEntity<ApiResponse<SupplierResponse>> getSupplierByCode(@PathVariable String supplierCode) {
        SupplierResponse response = supplierService.getSupplierByCode(supplierCode);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists all registered suppliers.
     *
     * @return ApiResponse containing the list of SupplierResponse.
     */
    @GetMapping
    @Operation(summary = "List all suppliers")
    public ResponseEntity<ApiResponse<List<SupplierResponse>>> getAllSuppliers() {
        List<SupplierResponse> response = supplierService.getAllSuppliers();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
