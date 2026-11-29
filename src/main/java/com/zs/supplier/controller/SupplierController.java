package com.zs.supplier.controller;

import com.zs.supplier.dto.SupplierUpdateRequest;
import com.zs.common.response.ApiResponse;
import com.zs.supplier.dto.SupplierProductRequest;
import com.zs.supplier.dto.SupplierProductResponse;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    // ------------------------------------------------------------------ supplier catalog

    @GetMapping("/{id}/products")
    @Operation(summary = "List the chemicals a supplier can supply, with price and maximum supply quantity")
    public ResponseEntity<ApiResponse<List<SupplierProductResponse>>> getCatalog(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(supplierService.getCatalog(id)));
    }

    @PutMapping("/{id}/products/{productId}")
    @Operation(summary = "Add a chemical to a supplier's catalog, or update its price and maximum supply quantity")
    public ResponseEntity<ApiResponse<SupplierProductResponse>> saveCatalogEntry(
            @PathVariable Long id, @PathVariable Long productId, @Valid @RequestBody SupplierProductRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(supplierService.saveCatalogEntry(id, productId, request)));
    }

    @DeleteMapping("/{id}/products/{productId}")
    @Operation(summary = "Remove a chemical from a supplier's catalog")
    public ResponseEntity<ApiResponse<Void>> removeCatalogEntry(@PathVariable Long id, @PathVariable Long productId) {
        supplierService.removeCatalogEntry(id, productId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/offers")
    @Operation(summary = "All supplier offers for a chemical, cheapest first (nearest first on equal price)")
    public ResponseEntity<ApiResponse<List<SupplierProductResponse>>> getOffersForProduct(@RequestParam Long productId) {
        return ResponseEntity.ok(ApiResponse.ok(supplierService.getOffersForProduct(productId)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a supplier (code cannot change); set active=false to exclude it from sourcing")
    public ResponseEntity<ApiResponse<SupplierResponse>> updateSupplier(@PathVariable Long id,
                                                                        @Valid @RequestBody SupplierUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(supplierService.updateSupplier(id, request), "Supplier updated"));
    }
}
