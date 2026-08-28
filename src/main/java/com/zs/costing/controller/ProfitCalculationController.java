package com.zs.costing.controller;

import com.zs.common.response.ApiResponse;
import com.zs.costing.dto.OrderProfitAnalysisResponse;
import com.zs.costing.dto.ProfitCalculationRequest;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.ProfitCalculationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for chemical Cost of Goods Sold (COGS), multi-tier profit/loss, and margin calculations.
 */
@RestController
@RequestMapping("/api/v1/costing")
@RequiredArgsConstructor
@Tag(name = "Profit & Loss Calculations", description = "Operations for multi-tier chemical cost analysis, shortage replenishment margin computation, and deal profitability")
public class ProfitCalculationController {

    private final ProfitCalculationService profitCalculationService;

    /**
     * Simulates profit & loss for a custom customer deal, breaking down existing stock vs shortage procurement.
     *
     * @param request The simulation input payload.
     * @return ApiResponse containing the detailed ProfitCalculationResponse.
     */
    @PostMapping("/simulate")
    @Operation(summary = "Simulate multi-tier deal profit & loss calculation")
    public ResponseEntity<ApiResponse<ProfitCalculationResponse>> simulateProfitCalculation(
            @Valid @RequestBody ProfitCalculationRequest request) {
        ProfitCalculationResponse response = profitCalculationService.calculateProfit(request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Profit & loss calculation completed successfully"));
    }

    /**
     * Retrieves the exact profit & loss analysis and tier breakdown for an existing sales order.
     *
     * @param salesOrderId The sales order database ID.
     * @return ApiResponse containing the OrderProfitAnalysisResponse.
     */
    @GetMapping("/sales-orders/{salesOrderId}")
    @Operation(summary = "Get detailed profit analysis for a sales order")
    public ResponseEntity<ApiResponse<OrderProfitAnalysisResponse>> getSalesOrderProfitAnalysis(
            @PathVariable Long salesOrderId) {
        OrderProfitAnalysisResponse response = profitCalculationService.getProfitAnalysisBySalesOrder(salesOrderId);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists profit & loss analyses for all sales orders.
     *
     * @return ApiResponse containing list of OrderProfitAnalysisResponse.
     */
    @GetMapping("/sales-orders")
    @Operation(summary = "List profit & loss analyses for all sales orders")
    public ResponseEntity<ApiResponse<List<OrderProfitAnalysisResponse>>> getAllSalesOrderProfitAnalyses() {
        List<OrderProfitAnalysisResponse> response = profitCalculationService.getAllOrderProfitAnalyses();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
