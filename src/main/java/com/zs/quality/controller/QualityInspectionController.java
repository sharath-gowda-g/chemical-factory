package com.zs.quality.controller;

import com.zs.common.response.ApiResponse;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.service.QualityInspectionService;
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
 * REST controller for chemical quality control (QC) lab tests, lot release decisions, and COA generation.
 */
@RestController
@RequestMapping("/api/v1/qc-inspections")
@RequiredArgsConstructor
@Tag(name = "Quality Control & COA", description = "Operations for chemical lab inspections, releasing lots, and COA generation")
public class QualityInspectionController {

    private final QualityInspectionService qualityInspectionService;

    /**
     * Records a QC inspection for a quarantined lot. If PASSED, releases the lot to available inventory and generates a Certificate of Analysis (COA).
     *
     * @param request The quality inspection payload containing test parameters and pass/fail status.
     * @return ApiResponse containing the QualityInspectionResponse.
     */
    @PostMapping
    @Operation(summary = "Perform QC inspection on a quarantined chemical lot and release or reject it")
    public ResponseEntity<ApiResponse<QualityInspectionResponse>> createInspection(@Valid @RequestBody QualityInspectionRequest request) {
        QualityInspectionResponse response = qualityInspectionService.createInspection(request);
        String msg = response.getStatus().name().equals("PASSED")
                ? "QC Inspection PASSED. Lot released to inventory and COA generated."
                : "QC Inspection FAILED. Lot marked REJECTED and isolated.";
        return new ResponseEntity<>(ApiResponse.success(msg, response), HttpStatus.CREATED);
    }

    /**
     * Retrieves a QC inspection record by ID.
     *
     * @param id The inspection database ID.
     * @return ApiResponse containing QualityInspectionResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get QC inspection record by ID")
    public ResponseEntity<ApiResponse<QualityInspectionResponse>> getInspectionById(@PathVariable Long id) {
        QualityInspectionResponse response = qualityInspectionService.getInspectionById(id);
        return ResponseEntity.ok(ApiResponse.success("Inspection record retrieved successfully", response));
    }

    /**
     * Lists all QC inspection records.
     *
     * @return ApiResponse containing list of QualityInspectionResponse.
     */
    @GetMapping
    @Operation(summary = "List all QC inspections")
    public ResponseEntity<ApiResponse<List<QualityInspectionResponse>>> getAllInspections() {
        List<QualityInspectionResponse> response = qualityInspectionService.getAllInspections();
        return ResponseEntity.ok(ApiResponse.success("All QC inspections retrieved successfully", response));
    }
}
