package com.zs.supplierportal.controller;

import com.zs.common.response.ApiResponse;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.supplier.dto.SupplierProductResponse;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplierportal.service.SupplierPortalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only API for supplier portal users (ROLE_SUPPLIER, enforced in {@code SecurityConfig}).
 */
@RestController
@RequestMapping("/api/v1/supplier-portal")
@RequiredArgsConstructor
@Tag(name = "Supplier Portal", description = "Suppliers view the purchase orders placed with them (ROLE_SUPPLIER only)")
public class SupplierPortalController {

    private final SupplierPortalService supplierPortalService;

    @GetMapping("/profile")
    @Operation(summary = "The signed-in supplier's company profile")
    public ResponseEntity<ApiResponse<SupplierResponse>> getProfile(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(supplierPortalService.getProfile(authentication.getName())));
    }

    @GetMapping("/products")
    @Operation(summary = "Chemicals the signed-in supplier supplies, with price and maximum supply per order")
    public ResponseEntity<ApiResponse<List<SupplierProductResponse>>> getMyCatalog(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(supplierPortalService.getMyCatalog(authentication.getName())));
    }

    @GetMapping("/purchase-orders")
    @Operation(summary = "Purchase orders placed with the signed-in supplier, newest first")
    public ResponseEntity<ApiResponse<List<PurchaseOrderResponse>>> getMyPurchaseOrders(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(supplierPortalService.getMyPurchaseOrders(authentication.getName())));
    }

    @GetMapping("/purchase-orders/{id}")
    @Operation(summary = "One purchase order placed with the signed-in supplier")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> getMyPurchaseOrder(Authentication authentication,
                                                                                  @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(supplierPortalService.getMyPurchaseOrder(authentication.getName(), id)));
    }
}
