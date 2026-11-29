package com.zs.auth.dto;

import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Read-only view of a user account for administrators. Never exposes the password hash.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSummaryResponse {

    private Long id;
    private String email;
    private String fullName;
    private Role role;
    private String companyName;
    private Boolean active;
    private Boolean emailVerified;
    private LocalDateTime createdAt;
    private Long supplierId;
    /** True while sign-in is refused after too many failed attempts. */
    private Boolean locked;
    private LocalDateTime lockedUntil;

    public static UserSummaryResponse from(User user) {
        return UserSummaryResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .companyName(user.getCompanyName())
                .active(user.getIsActive())
                .emailVerified(user.getIsEmailVerified())
                .createdAt(user.getCreatedAt())
                .supplierId(user.getSupplierId())
                .locked(user.isLockedAt(LocalDateTime.now()))
                .lockedUntil(user.isLockedAt(LocalDateTime.now()) ? user.getLockedUntil() : null)
                .build();
    }
}
