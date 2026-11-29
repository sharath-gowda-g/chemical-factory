package com.zs.auth.service;

import com.zs.auth.dto.CreateUserRequest;
import com.zs.auth.dto.UserSummaryResponse;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.common.exception.DuplicateResourceException;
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

    /**
     * Creates an active account with the requested role. The email is treated as verified
     * because an administrator is vouching for it.
     *
     * @throws DuplicateResourceException if the email is already registered.
     */
    @Transactional
    public UserSummaryResponse createUser(CreateUserRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }

        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName().trim())
                .role(request.getRole())
                .companyName(request.getCompanyName() != null ? request.getCompanyName().trim() : null)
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
