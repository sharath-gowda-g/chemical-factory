package com.zs.auth.service;

import com.zs.audit.Audited;
import com.zs.auth.dto.CreateUserRequest;
import com.zs.auth.dto.UserSummaryResponse;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.auth.enums.Role;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Administrator-only user management. This is the only way to obtain a
 * non-customer role; public registration always yields a customer account.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserAdminService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SupplierService supplierService;

    /**
     * Creates an active account with the requested role. The email is treated as verified
     * because an administrator is vouching for it.
     * <p>
     * A {@code ROLE_SUPPLIER} account must name an existing supplier; no other role may.
     *
     * @throws DuplicateResourceException if the email is already registered.
     * @throws InvalidRequestException    if the supplier link does not match the role.
     * @throws ResourceNotFoundException  if the named supplier does not exist.
     */
    @Transactional
    @Audited(action = "USER_CREATED", entityType = "User", details = "#result.email + ' as ' + #result.role")
    public UserSummaryResponse createUser(CreateUserRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }

        String companyName = request.getCompanyName() != null ? request.getCompanyName().trim() : null;
        Long supplierId = null;
        if (request.getRole() == Role.ROLE_SUPPLIER) {
            if (request.getSupplierId() == null) {
                throw new InvalidRequestException("supplierId is required for a ROLE_SUPPLIER account.");
            }
            Supplier supplier = supplierService.getSupplierEntity(request.getSupplierId());
            supplierId = supplier.getId();
            if (companyName == null || companyName.isBlank()) {
                companyName = supplier.getName();
            }
        } else if (request.getSupplierId() != null) {
            throw new InvalidRequestException("supplierId can only be set for a ROLE_SUPPLIER account.");
        }

        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName().trim())
                .role(request.getRole())
                .companyName(companyName)
                .supplierId(supplierId)
                .isActive(true)
                .isEmailVerified(true)
                .build();

        User saved = userRepository.save(user);
        log.info("Administrator provisioned user {} with role {}", saved.getEmail(), saved.getRole());
        return UserSummaryResponse.from(saved);
    }

    /**
     * Activates or deactivates an account. Deactivation signs the user out everywhere immediately.
     *
     * @param actingAdminEmail the administrator making the change (cannot deactivate themselves)
     */
    @Transactional
    @Audited(action = "USER_STATUS_CHANGED", entityType = "User",
            details = "#result.email + (#active ? ' activated' : ' deactivated')")
    public UserSummaryResponse setActive(Long userId, boolean active, String actingAdminEmail) {
        User user = requireUser(userId);
        if (!active && user.getEmail().equalsIgnoreCase(actingAdminEmail)) {
            throw new InvalidRequestException("You cannot deactivate your own account.");
        }
        user.setIsActive(active);
        if (!active) {
            user.revokeAllSessions();
        }
        return UserSummaryResponse.from(userRepository.save(user));
    }

    /** Lifts a failed-sign-in lockout. */
    @Transactional
    @Audited(action = "USER_UNLOCKED", entityType = "User", details = "#result.email")
    public UserSummaryResponse unlock(Long userId) {
        User user = requireUser(userId);
        user.setLockedUntil(null);
        user.setFailedLoginAttempts(0);
        return UserSummaryResponse.from(userRepository.save(user));
    }

    /** Sets a temporary password for a user; clears any lockout and signs them out everywhere. */
    @Transactional
    @Audited(action = "USER_PASSWORD_RESET_BY_ADMIN", entityType = "User", details = "#result.email")
    public UserSummaryResponse resetPassword(Long userId, String newPassword) {
        User user = requireUser(userId);
        user.changePasswordHash(passwordEncoder.encode(newPassword), LocalDateTime.now());
        return UserSummaryResponse.from(userRepository.save(user));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
    }

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> listUsers() {
        return userRepository.findAll(OLDEST_FIRST).stream()
                .map(UserSummaryResponse::from)
                .toList();
    }
}
