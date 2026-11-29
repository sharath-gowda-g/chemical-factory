package com.zs.inventory.controller;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import com.zs.inventory.service.InventoryStockService;
import com.zs.common.response.ApiResponse;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.service.InventoryService;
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
 * REST controller for receiving raw materials into Quarantine and managing factory chemical lots.
 */
@RestController
@Validated
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@Tag(name = "Inventory", description = "Chemical Lot and Receiving Operations")
public class InventoryController {

    private final InventoryService inventoryService;
    private final InventoryStockService inventoryStockService;

    @PostMapping("/receive")
    @Operation(summary = "Receive shipment from PO into Quarantine", description = "Generates internal chemical lot number and places materials into QUARANTINE.")
    public ResponseEntity<ApiResponse<MaterialLotResponse>> receiveLot(@Valid @RequestBody ReceiveLotRequest request) {
        MaterialLotResponse response = inventoryService.receiveLot(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Materials received into Quarantine successfully"));
    }

    @GetMapping("/lots/{id}")
    @Operation(summary = "Get lot by ID", description = "Retrieves a tracked chemical lot by its database ID.")
    public ResponseEntity<ApiResponse<MaterialLotResponse>> getLotById(@PathVariable Long id) {
        MaterialLotResponse response = inventoryService.getLotById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping("/lots/expiring")
    @Operation(summary = "Quarantined or released lots expiring within N days (default 30), soonest first")
    public ResponseEntity<ApiResponse<List<MaterialLotResponse>>> getExpiringLots(
            @RequestParam(defaultValue = "30") @Min(0) @Max(3650) int days) {
        return ResponseEntity.ok(ApiResponse.ok(inventoryService.getLotsExpiringWithin(days)));
    }

    @PostMapping("/lots/expire")
    @Operation(summary = "Run the shelf-life check now: mark lots past their expiry date as EXPIRED (also runs daily)")
    public ResponseEntity<ApiResponse<InventoryStockService.ExpiryRunResult>> expireLots() {
        InventoryStockService.ExpiryRunResult result = inventoryStockService.expireLots();
        return ResponseEntity.ok(ApiResponse.ok(result, result.expiredCount() + " lot(s) marked EXPIRED"));
    }

    @GetMapping("/lots")
    @Operation(summary = "List all chemical lots", description = "Retrieves all chemical lots across warehouse zones.")
    public ResponseEntity<ApiResponse<List<MaterialLotResponse>>> getAllLots() {
        List<MaterialLotResponse> response = inventoryService.getAllLots();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
