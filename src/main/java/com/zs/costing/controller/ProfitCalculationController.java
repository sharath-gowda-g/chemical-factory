package com.zs.costing.controller;

import com.zs.common.response.ApiResponse;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.OrderProfitAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for chemical Cost of Goods Sold (COGS), multi-tier profit/loss, and margin calculations.
 */
@RestController
@RequestMapping("/api/v1/costing")
@RequiredArgsConstructor
@Tag(name = "Profit & Loss Calculations", description = "Operations for sales order profit & loss analysis, multi-lot FIFO cost audit, and margin tracking")
public class ProfitCalculationController {

    private final OrderProfitAnalysisService orderProfitAnalysisService;

    /**
     * Retrieves the exact profit & loss analysis and tier breakdown for an existing sales order.
     *
     * @param salesOrderId The sales order database ID.
     * @return ApiResponse containing the ProfitCalculationResponse.
     */
    @GetMapping("/sales-orders/{salesOrderId}")
    @Operation(summary = "Get detailed profit analysis for a sales order")
    public ResponseEntity<ApiResponse<ProfitCalculationResponse>> getSalesOrderProfitAnalysis(
            @PathVariable Long salesOrderId) {
        ProfitCalculationResponse response = orderProfitAnalysisService.getProfitAnalysisBySalesOrder(salesOrderId);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists profit & loss analyses for all sales orders.
     *
     * @return ApiResponse containing list of ProfitCalculationResponse.
     */
    @GetMapping("/sales-orders")
    @Operation(summary = "List profit & loss analyses for all sales orders")
    public ResponseEntity<ApiResponse<List<ProfitCalculationResponse>>> getAllSalesOrderProfitAnalyses() {
        List<ProfitCalculationResponse> response = orderProfitAnalysisService.getAllOrderProfitAnalyses();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
