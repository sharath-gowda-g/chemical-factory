package com.zs.auth.model;

import com.zs.auth.enums.Role;
import com.zs.common.model.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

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
}
