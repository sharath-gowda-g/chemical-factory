package com.zs.fulfillment.controller;

import com.zs.common.response.ApiResponse;
import com.zs.fulfillment.dto.LotAllocationView;
import com.zs.inventory.dto.StockMovementResponse;
import com.zs.inventory.service.InventoryStockService;
import com.zs.fulfillment.service.LotTraceService;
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
 * Lot traceability: the stock ledger of a lot and the sales orders that consumed it. Lives in the
 * fulfillment (application) layer because it combines inventory and sales data, which keeps the
 * inventory module independent of the sales module.
 */
@RestController
@RequestMapping("/api/v1/inventory/lots/{id}")
@RequiredArgsConstructor
@Tag(name = "Inventory Traceability", description = "Stock ledger and order allocations of a lot")
public class LotTraceController {

    private final InventoryStockService inventoryStockService;
    private final LotTraceService lotTraceService;

    @GetMapping("/movements")
    @Operation(summary = "Every stock change of a lot, oldest first")
    public ResponseEntity<ApiResponse<List<StockMovementResponse>>> getMovements(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(inventoryStockService.getMovements(id)));
    }

    @GetMapping("/allocations")
    @Operation(summary = "Sales orders that consumed this lot (exact quantities and costs)")
    public ResponseEntity<ApiResponse<List<LotAllocationView>>> getAllocations(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(lotTraceService.getAllocations(id)));
    }
}
