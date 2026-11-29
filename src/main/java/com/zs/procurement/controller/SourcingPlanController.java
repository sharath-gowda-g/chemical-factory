package com.zs.procurement.controller;

import com.zs.common.response.ApiResponse;
import com.zs.procurement.dto.SourcingPlanResponse;
import com.zs.procurement.service.ProcurementPlanningService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Preview of automatic sourcing: how a quantity would be split across suppliers.
 */
@RestController
@RequestMapping("/api/v1/procurement")
@RequiredArgsConstructor
@Validated
@Tag(name = "Procurement Sourcing", description = "Cheapest-first supplier sourcing plans")
public class SourcingPlanController {

    private final ProcurementPlanningService procurementPlanningService;

    @GetMapping("/sourcing-plan")
    @Operation(summary = "Preview how a quantity of a chemical would be sourced (cheapest first, nearest on equal price); places nothing")
    public ResponseEntity<ApiResponse<SourcingPlanResponse>> previewPlan(@RequestParam Long productId,
                                                                         @RequestParam @Positive BigDecimal quantity) {
        return ResponseEntity.ok(ApiResponse.ok(procurementPlanningService.previewPlan(productId, quantity)));
    }
}
