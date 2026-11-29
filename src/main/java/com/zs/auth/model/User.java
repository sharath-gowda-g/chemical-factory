package com.zs.auth.model;

import com.zs.auth.enums.Role;
import com.zs.common.model.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * User account entity representing factory operators, administrators, or customer accounts.
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class User extends BaseEntity {

    @Column(name = "email", nullable = false, unique = true, length = 100)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    @Column(name = "company_name", length = 150)
    private String companyName;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "is_email_verified", nullable = false)
    private Boolean isEmailVerified = false;

    /**
     * Supplier company this login belongs to; set only for {@code ROLE_SUPPLIER} accounts.
     * Stored as an id (not an entity association) to keep the auth module independent of the
     * supplier module's persistence model.
     */
    @Column(name = "supplier_id")
    private Long supplierId;

    /**
     * Customer company this login belongs to; set only for {@code ROLE_CUSTOMER} accounts, on their
     * first portal order. Stored as an id to keep the auth module independent of the customer module.
     */
    @Column(name = "customer_id")
    private Long customerId;

    /** Consecutive failed sign-ins since the last success or lock. */
    @Builder.Default
    @Column(name = "failed_login_attempts", nullable = false)
    private Integer failedLoginAttempts = 0;

    /** Sign-in is refused until this time after too many failed attempts. */
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /**
     * Embedded in every JWT issued to this user. Incrementing it invalidates all existing tokens
     * (logout, password change or reset, deactivation).
     */
    @Builder.Default
    @Column(name = "token_version", nullable = false)
    private Integer tokenVersion = 0;

    @Column(name = "password_changed_at")
    private LocalDateTime passwordChangedAt;

    public boolean isLockedAt(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Invalidates every token issued so far. */
    public void revokeAllSessions() {
        tokenVersion = (tokenVersion == null ? 0 : tokenVersion) + 1;
    }

    /** Sets a new password hash, clears any lockout and revokes existing sessions. */
    public void changePasswordHash(String newPasswordHash, LocalDateTime now) {
        passwordHash = newPasswordHash;
        passwordChangedAt = now;
        failedLoginAttempts = 0;
        lockedUntil = null;
        revokeAllSessions();
    }
}
