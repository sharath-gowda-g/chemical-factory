package com.zs.auth.controller;

import com.zs.auth.dto.CreateUserRequest;
import com.zs.auth.dto.UserSummaryResponse;
import com.zs.auth.service.UserAdminService;
import com.zs.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

    @GetMapping
    @Operation(summary = "List all user accounts")
    public ResponseEntity<ApiResponse<List<UserSummaryResponse>>> listUsers() {
        return ResponseEntity.ok(ApiResponse.ok(userAdminService.listUsers()));
    }
}
