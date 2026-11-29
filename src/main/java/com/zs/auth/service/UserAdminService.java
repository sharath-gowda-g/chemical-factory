package com.zs.auth.service;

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

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> listUsers() {
        return userRepository.findAll(OLDEST_FIRST).stream()
                .map(UserSummaryResponse::from)
                .toList();
    }
}
