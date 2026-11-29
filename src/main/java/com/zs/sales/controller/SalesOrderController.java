package com.zs.sales.controller;

import com.zs.common.dto.CancelRequest;
import com.zs.common.response.ApiResponse;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.fulfillment.service.SalesOrderPlacementService;
import com.zs.sales.service.SalesOrderService;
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
 * REST controller for managing customer sales orders and demand entries.
 */
@RestController
@RequestMapping("/api/v1/sales-orders")
@RequiredArgsConstructor
@Tag(name = "Sales Order Management", description = "Operations for creating and tracking sales orders and line items")
public class SalesOrderController {

    private final SalesOrderService salesOrderService;
    private final SalesOrderPlacementService salesOrderPlacementService;

    /**
     * Creates a new customer sales order with line items.
     *
     * @param request Sales order request payload containing items, quantities, and pricing.
     * @return ApiResponse containing the created SalesOrderResponse.
     */
    @PostMapping
    @Operation(summary = "Create a new sales order; any raw material shortage is sourced automatically (cheapest supplier first)")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> createSalesOrder(@Valid @RequestBody SalesOrderRequest request) {
        SalesOrderResponse response = salesOrderPlacementService.placeStaffOrder(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Sales order created successfully"), HttpStatus.CREATED);
    }

    /**
     * Retrieves a sales order by database ID.
     *
     * @param id The sales order ID.
     * @return ApiResponse containing the SalesOrderResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get sales order by ID")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> getSalesOrderById(@PathVariable Long id) {
        SalesOrderResponse response = salesOrderService.getSalesOrderById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Retrieves a sales order by order number.
     *
     * @param orderNumber The order number string (e.g. SO-2026-101).
     * @return ApiResponse containing the SalesOrderResponse.
     */
    @GetMapping("/order-number/{orderNumber}")
    @Operation(summary = "Get sales order by order number")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> getSalesOrderByOrderNumber(@PathVariable String orderNumber) {
        SalesOrderResponse response = salesOrderService.getSalesOrderByOrderNumber(orderNumber);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists all sales orders.
     *
     * @return ApiResponse containing the list of SalesOrderResponse.
     */
    @GetMapping
    @Operation(summary = "List all sales orders")
    public ResponseEntity<ApiResponse<List<SalesOrderResponse>>> getAllSalesOrders() {
        List<SalesOrderResponse> response = salesOrderService.getAllSalesOrders();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Fulfills and dispatches a confirmed sales order.
     * Consumes physical inventory from available released chemical lots using FIFO.
     *
     * @param id The sales order ID.
     * @return ApiResponse containing the updated SalesOrderResponse.
     */
    @PostMapping("/{id}/deliver")
    @Operation(summary = "Deliver and dispatch sales order, deducting warehouse lot inventory")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> deliverSalesOrder(@PathVariable Long id) {
        SalesOrderResponse response = salesOrderService.deliverSalesOrder(id);
        return ResponseEntity.ok(ApiResponse.ok(response, "Sales order dispatched and delivered successfully. Inventory deducted."));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a confirmed (not yet delivered) sales order, with a reason")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> cancelSalesOrder(@PathVariable Long id,
                                                                            @Valid @RequestBody CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(salesOrderService.cancelSalesOrder(id, request.getReason()), "Sales order cancelled"));
    }
}
