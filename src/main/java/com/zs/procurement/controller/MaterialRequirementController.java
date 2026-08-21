package com.zs.procurement.controller;

import com.zs.common.response.ApiResponse;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.service.MaterialRequirementService;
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
 * REST controller for calculating and inspecting Material Requirements Planning (MRP) shortages.
 */
@RestController
@RequestMapping("/api/v1/material-requirements")
@RequiredArgsConstructor
@Tag(name = "Material Requirement Planning (MRP)", description = "Operations for demand analysis and calculating chemical shortages")
public class MaterialRequirementController {

    private final MaterialRequirementService materialRequirementService;

    /**
     * Analyzes demand for a given Sales Order, checks available inventory, and calculates raw material shortages.
     *
     * @param salesOrderId The sales order database ID.
     * @return ApiResponse containing the list of calculated MaterialRequirementResponse.
     */
    @GetMapping("/{salesOrderId}")
    @Operation(summary = "Calculate and retrieve material requirements/shortages for a sales order")
    public ResponseEntity<ApiResponse<List<MaterialRequirementResponse>>> getRequirementsBySalesOrder(
            @PathVariable Long salesOrderId) {
        List<MaterialRequirementResponse> response = materialRequirementService
                .calculateAndGetRequirementsBySalesOrder(salesOrderId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Material requirements calculated successfully"));
    }

    /**
     * Lists all material requirements across the system.
     *
     * @return ApiResponse containing all MaterialRequirementResponse records.
     */
    @GetMapping
    @Operation(summary = "List all material requirements")
    public ResponseEntity<ApiResponse<List<MaterialRequirementResponse>>> getAllRequirements() {
        List<MaterialRequirementResponse> response = materialRequirementService.getAllRequirements();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
