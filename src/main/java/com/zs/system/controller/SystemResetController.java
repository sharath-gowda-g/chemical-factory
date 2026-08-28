package com.zs.system.controller;

import com.zs.common.response.ApiResponse;
import com.zs.system.service.SystemResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST controller for administrative system operations such as test data reset.
 */
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
@Tag(name = "System Administration", description = "Operations for database resets and test environments")
public class SystemResetController {

    private final SystemResetService systemResetService;

    /**
     * Clears all transactional and master data from the database and resets ID sequences.
     *
     * @return ApiResponse confirming system reset.
     */
    @PostMapping("/reset")
    @Operation(summary = "Reset and clear all factory data for clean slate testing")
    public ResponseEntity<ApiResponse<Map<String, String>>> resetAllData() {
        systemResetService.resetAllData();
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
                "status", "CLEARED",
                "message", "All factory data cleared successfully"
        )));
    }
}
