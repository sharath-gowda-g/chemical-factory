package com.zs.sales.controller;

import com.zs.common.response.ApiResponse;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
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

@RestController
@RequestMapping("/api/v1/sales-orders")
@RequiredArgsConstructor
@Tag(name = "Sales Order Management", description = "APIs for managing sales orders and customer demand")
public class SalesOrderController {

    private final SalesOrderService salesOrderService;

    @PostMapping
    @Operation(summary = "Create a new sales order")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> createSalesOrder(@Valid @RequestBody SalesOrderRequest request) {
        SalesOrderResponse response = salesOrderService.createSalesOrder(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Sales order created successfully"), HttpStatus.CREATED);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get sales order by ID")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> getSalesOrderById(@PathVariable Long id) {
        SalesOrderResponse orderResponse = salesOrderService.getSalesOrderById(id);
        return ResponseEntity.ok(ApiResponse.ok(orderResponse));
    }

    @GetMapping("/order-number/{orderNumber}")
    @Operation(summary = "Get sales order by Order Number")
    public ResponseEntity<ApiResponse<SalesOrderResponse>> getSalesOrderByOrderNumber(@PathVariable String orderNumber) {
        SalesOrderResponse orderResponse = salesOrderService.getSalesOrderByOrderNumber(orderNumber);
        return ResponseEntity.ok(ApiResponse.ok(orderResponse));
    }

    @GetMapping
    @Operation(summary = "Get all sales orders")
    public ResponseEntity<ApiResponse<List<SalesOrderResponse>>> getAllSalesOrders() {
        List<SalesOrderResponse> responses = salesOrderService.getAllSalesOrders();
        return ResponseEntity.ok(ApiResponse.ok(responses));
    }
}
