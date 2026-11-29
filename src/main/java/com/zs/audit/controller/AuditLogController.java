package com.zs.audit.controller;

import com.zs.audit.dto.AuditLogPageResponse;
import com.zs.audit.service.AuditService;
import com.zs.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Audit trail viewer. Restricted to ROLE_ADMIN by the {@code /api/v1/admin/**} rule in {@code SecurityConfig}.
 */
@RestController
@RequestMapping("/api/v1/admin/audit-log")
@RequiredArgsConstructor
@Tag(name = "Admin: Audit Log", description = "Who did what, when and from where (ROLE_ADMIN only)")
public class AuditLogController {

    private final AuditService auditService;

    @GetMapping
    @Operation(summary = "Search the audit trail, newest first")
    public ResponseEntity<ApiResponse<AuditLogPageResponse>> search(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(ApiResponse.ok(auditService.search(action, entityType, actor, page, size)));
    }
}
