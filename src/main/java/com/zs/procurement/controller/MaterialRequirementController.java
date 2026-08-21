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

@RestController
@RequestMapping("/api/v1/material-requirements")
@RequiredArgsConstructor
@Tag(name = "Material Requirement Planning", description = "APIs for calculating and tracking material requirements and shortages")
public class MaterialRequirementController {

    private final MaterialRequirementService materialRequirementService;

    @GetMapping("/{salesOrderId}")
    @Operation(summary = "Calculate and get material requirements for a Sales Order")
    public ResponseEntity<ApiResponse<List<MaterialRequirementResponse>>> getRequirementsBySalesOrder(
            @PathVariable Long salesOrderId) {
        List<MaterialRequirementResponse> responses = materialRequirementService.calculateAndGetRequirementsBySalesOrder(salesOrderId);
        return ResponseEntity.ok(ApiResponse.ok(responses, "Material requirements calculated successfully"));
    }

    @GetMapping
    @Operation(summary = "Get all material requirements")
    public ResponseEntity<ApiResponse<List<MaterialRequirementResponse>>> getAllRequirements() {
        List<MaterialRequirementResponse> responses = materialRequirementService.getAllRequirements();
        return ResponseEntity.ok(ApiResponse.ok(responses));
    }

    @GetMapping("/detail/{id}")
    @Operation(summary = "Get material requirement by ID")
    public ResponseEntity<ApiResponse<MaterialRequirementResponse>> getRequirementById(@PathVariable Long id) {
        MaterialRequirementResponse response = materialRequirementService.getRequirementById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
