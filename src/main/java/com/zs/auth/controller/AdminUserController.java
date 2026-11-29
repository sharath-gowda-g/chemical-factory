package com.zs.auth.controller;

import com.zs.auth.dto.AdminPasswordResetRequest;
import com.zs.auth.dto.CreateUserRequest;
import com.zs.auth.dto.UserStatusRequest;
import com.zs.auth.dto.UserSummaryResponse;
import com.zs.auth.service.UserAdminService;
import com.zs.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Administrator user management. Access is restricted to ROLE_ADMIN in {@code SecurityConfig}.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@Tag(name = "Admin: User Management", description = "Provision staff accounts and review all users (ROLE_ADMIN only)")
public class AdminUserController {

    private final UserAdminService userAdminService;

    @PostMapping
    @Operation(summary = "Create a user with an explicit role (e.g. factory operator or administrator)")
    public ResponseEntity<ApiResponse<UserSummaryResponse>> createUser(@Valid @RequestBody CreateUserRequest request) {
        UserSummaryResponse created = userAdminService.createUser(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(created, "User account created"));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate an account (deactivation signs the user out everywhere)")
    public ResponseEntity<ApiResponse<UserSummaryResponse>> setStatus(@PathVariable Long id,
                                                                      @Valid @RequestBody UserStatusRequest request,
                                                                      Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(userAdminService.setActive(id, request.getActive(), authentication.getName())));
    }

    @PostMapping("/{id}/unlock")
    @Operation(summary = "Lift a failed-sign-in lockout")
    public ResponseEntity<ApiResponse<UserSummaryResponse>> unlock(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(userAdminService.unlock(id)));
    }

    @PostMapping("/{id}/reset-password")
    @Operation(summary = "Set a temporary password for a user (signs them out everywhere)")
    public ResponseEntity<ApiResponse<UserSummaryResponse>> resetPassword(@PathVariable Long id,
                                                                          @Valid @RequestBody AdminPasswordResetRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(userAdminService.resetPassword(id, request.getNewPassword())));
    }

    @GetMapping
    @Operation(summary = "List all user accounts")
    public ResponseEntity<ApiResponse<List<UserSummaryResponse>>> listUsers() {
        return ResponseEntity.ok(ApiResponse.ok(userAdminService.listUsers()));
    }
}
