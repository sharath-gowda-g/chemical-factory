package com.zs.inventory.controller;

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
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@Tag(name = "Inventory", description = "Chemical Lot and Receiving Operations")
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping("/receive")
    @Operation(summary = "Receive shipment from PO into Quarantine", description = "Generates internal chemical lot numbers and places materials into QUARANTINE.")
    public ResponseEntity<ApiResponse<List<MaterialLotResponse>>> receiveLots(@Valid @RequestBody ReceiveLotRequest request) {
        List<MaterialLotResponse> response = inventoryService.receiveLots(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Materials received into Quarantine successfully"));
    }

    @GetMapping("/lots/{id}")
    @Operation(summary = "Get lot by ID", description = "Retrieves a tracked chemical lot by its database ID.")
    public ResponseEntity<ApiResponse<MaterialLotResponse>> getLotById(@PathVariable Long id) {
        MaterialLotResponse response = inventoryService.getLotById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @GetMapping("/lots")
    @Operation(summary = "List all chemical lots", description = "Retrieves all chemical lots across warehouse zones.")
    public ResponseEntity<ApiResponse<List<MaterialLotResponse>>> getAllLots() {
        List<MaterialLotResponse> response = inventoryService.getAllLots();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
