package com.zs.production.controller;

import com.zs.common.dto.CancelRequest;
import com.zs.common.enums.ProductionBatchStatus;
import com.zs.common.response.ApiResponse;
import com.zs.production.dto.CompleteBatchRequest;
import com.zs.production.dto.PlanBatchRequest;
import com.zs.production.dto.ProductionBatchResponse;
import com.zs.production.service.ProductionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/production-batches")
@RequiredArgsConstructor
@Tag(name = "Production", description = "Plan, start and complete production batches of finished chemicals")
public class ProductionBatchController {

    private final ProductionService productionService;

    @GetMapping
    @Operation(summary = "Production batches, newest first; optionally by status")
    public ResponseEntity<ApiResponse<List<ProductionBatchResponse>>> getBatches(
            @RequestParam(required = false) ProductionBatchStatus status) {
        return ResponseEntity.ok(ApiResponse.ok(productionService.getBatches(status)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One batch with its raw materials, availability and the lots used")
    public ResponseEntity<ApiResponse<ProductionBatchResponse>> getBatch(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(productionService.getBatch(id)));
    }

    @PostMapping
    @Operation(summary = "Plan a batch of a product that has a recipe")
    public ResponseEntity<ApiResponse<ProductionBatchResponse>> planBatch(@Valid @RequestBody PlanBatchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(productionService.planBatch(request), "Production batch planned"));
    }

    @PostMapping("/{id}/start")
    @Operation(summary = "Issue the raw materials (earliest expiry first) and start production")
    public ResponseEntity<ApiResponse<ProductionBatchResponse>> startBatch(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(productionService.startBatch(id), "Production started"));
    }

    @PostMapping("/{id}/complete")
    @Operation(summary = "Record the actual output; it becomes a quarantine lot awaiting QC (0 = failed batch)")
    public ResponseEntity<ApiResponse<ProductionBatchResponse>> completeBatch(@PathVariable Long id,
                                                                              @Valid @RequestBody CompleteBatchRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(productionService.completeBatch(id, request), "Production completed"));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a batch that has not started")
    public ResponseEntity<ApiResponse<ProductionBatchResponse>> cancelBatch(@PathVariable Long id,
                                                                            @Valid @RequestBody CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(productionService.cancelBatch(id, request.getReason()), "Batch cancelled"));
    }
}
