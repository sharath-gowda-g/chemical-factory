package com.zs.procurement.controller;

import com.zs.common.dto.CancelRequest;
import com.zs.common.response.ApiResponse;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.AcceptPurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.service.PurchaseOrderService;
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
 * REST controller for issuing and managing purchase orders to raw material suppliers.
 */
@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
@Tag(name = "Purchase Order Management", description = "Operations for creating and approving raw material procurement orders")
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    /**
     * Creates and approves a new purchase order for replenishment.
     *
     * @param request Purchase order payload with supplier ID and items.
     * @return ApiResponse containing the created PurchaseOrderResponse.
     */
    @PostMapping
    @Operation(summary = "Create a new purchase order")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> createPurchaseOrder(@Valid @RequestBody PurchaseOrderRequest request) {
        PurchaseOrderResponse response = purchaseOrderService.createPurchaseOrder(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Purchase order created successfully"), HttpStatus.CREATED);
    }

    /**
     * Retrieves a purchase order by database ID.
     *
     * @param id The purchase order ID.
     * @return ApiResponse containing the PurchaseOrderResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get purchase order by ID")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> getPurchaseOrderById(@PathVariable Long id) {
        PurchaseOrderResponse response = purchaseOrderService.getPurchaseOrderById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Retrieves a purchase order by PO number.
     *
     * @param poNumber Unique PO number string (e.g. PO-2026-101).
     * @return ApiResponse containing the PurchaseOrderResponse.
     */
    @GetMapping("/po-number/{poNumber}")
    @Operation(summary = "Get purchase order by PO number")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> getPurchaseOrderByPoNumber(@PathVariable String poNumber) {
        PurchaseOrderResponse response = purchaseOrderService.getPurchaseOrderByPoNumber(poNumber);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists all purchase orders.
     *
     * @return ApiResponse containing the list of PurchaseOrderResponse.
     */
    @GetMapping
    @Operation(summary = "List all purchase orders")
    public ResponseEntity<ApiResponse<List<PurchaseOrderResponse>>> getAllPurchaseOrders() {
        List<PurchaseOrderResponse> response = purchaseOrderService.getAllPurchaseOrders();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a purchase order that has not been received yet, with a reason")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> cancelPurchaseOrder(@PathVariable Long id,
                                                                                  @Valid @RequestBody CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(purchaseOrderService.cancelPurchaseOrder(id, request.getReason()), "Purchase order cancelled"));
    }

    @PostMapping("/{id}/accept")
    @Operation(summary = "Record the supplier's acceptance on its behalf (e.g. agreed by phone)")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> acceptOnBehalfOfSupplier(@PathVariable Long id,
                                                                                        @Valid @RequestBody AcceptPurchaseOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(purchaseOrderService.acceptOnBehalfOfSupplier(id,
                request.getDeliveryDate(), request.getNote()), "Purchase order accepted"));
    }
}
