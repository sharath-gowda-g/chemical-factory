package com.zs.auth.service;

import com.zs.auth.dto.*;
import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.auth.security.JwtTokenProvider;
import com.zs.audit.service.AuditService;
import com.zs.common.exception.AccountLockedException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    /** The only role a user can obtain through public self-registration. */
    static final Role SELF_REGISTRATION_ROLE = Role.ROLE_CUSTOMER;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final OtpService otpService;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;

    static final String OTP_REGISTRATION = "REGISTRATION";
    static final String OTP_PASSWORD_RESET = "PASSWORD_RESET";
    static final String FORGOT_PASSWORD_MESSAGE = "If an account exists for that email, a reset code has been sent.";

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        Optional<User> existingUserOpt = userRepository.findByEmailIgnoreCase(email);
        if (existingUserOpt.isPresent()) {
            User existing = existingUserOpt.get();
            if (Boolean.TRUE.equals(existing.getIsEmailVerified())) {
                throw new DuplicateResourceException("User", "email", email);
            }
            // If previous registration was unverified, update details and re-send OTP
            existing.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            existing.setFullName(request.getFullName().trim());
            existing.setRole(SELF_REGISTRATION_ROLE);
            existing.setCompanyName(request.getCompanyName() != null ? request.getCompanyName().trim() : null);
            existing.setIsActive(true);
            userRepository.save(existing);
        } else {
            User user = User.builder()
                    .email(email)
                    .passwordHash(passwordEncoder.encode(request.getPassword()))
                    .fullName(request.getFullName().trim())
                    .role(SELF_REGISTRATION_ROLE)
                    .companyName(request.getCompanyName() != null ? request.getCompanyName().trim() : null)
                    .isActive(true)
                    .isEmailVerified(false)
                    .build();
            userRepository.save(user);
        }

        // Generate and dispatch verification OTP
        otpService.generateAndSendOtp(email, OTP_REGISTRATION);

        return RegisterResponse.builder()
                .email(email)
                .message("Verification code dispatched to " + email + ". Please enter the 6-digit OTP to complete registration.")
                .otpSent(true)
                .expiresInSeconds(300L)
                .build();
    }

    @Transactional
    public AuthResponse verifyRegistrationOtp(VerifyOtpRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        // Validate OTP code
        otpService.verifyOtp(email, request.getOtpCode(), OTP_REGISTRATION);

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        user.setIsEmailVerified(true);
        user.setIsActive(true);
        User saved = userRepository.save(user);

        log.info("Email verified successfully for user: {}", email);

        auditService.recordIndependently(saved.getEmail(), saved.getRole().name(), "USER_REGISTERED", "User", saved.getId(),
                "Self-registered and verified email");
        return issueToken(saved);
    }

    @Transactional
    public RegisterResponse resendRegistrationOtp(SendOtpRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        if (Boolean.TRUE.equals(user.getIsEmailVerified())) {
            throw new InvalidRequestException("Account is already verified. Please sign in.");
        }

        otpService.generateAndSendOtp(email, OTP_REGISTRATION);

        return RegisterResponse.builder()
                .email(email)
                .message("A fresh verification code has been dispatched to " + email)
                .otpSent(true)
                .expiresInSeconds(300L)
                .build();
    }

    /**
     * Signs a user in.
     * <ul>
     *   <li>Unknown email and wrong password both give the same 401, so accounts cannot be discovered.</li>
     *   <li>Repeated failures lock the account temporarily ({@link LoginAttemptService}); a locked
     *       account is refused with 423 before the password is even checked.</li>
     * </ul>
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        Optional<User> existing = userRepository.findByEmailIgnoreCase(email);

        loginAttemptService.checkNotThrottled(email);
        if (existing.isPresent() && existing.get().isLockedAt(LocalDateTime.now())) {
            auditService.recordIndependently(email, null, "LOGIN_REFUSED_LOCKED", "User", existing.get().getId(), null);
            throw new AccountLockedException(existing.get().getLockedUntil());
        }

        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.getPassword()));
        } catch (AuthenticationException e) {
            loginAttemptService.recordFailure(email);
            throw e;
        }

        User user = existing.orElseThrow(() -> new BadCredentialsException("Invalid email or password"));
        if (!Boolean.TRUE.equals(user.getIsEmailVerified())) {
            throw new InvalidRequestException("Email address is not verified. Please verify your OTP to activate account.");
        }

        loginAttemptService.recordSuccess(user);
        auditService.recordIndependently(user.getEmail(), user.getRole().name(), "LOGIN_SUCCESS", "User", user.getId(), null);
        return issueToken(user);
    }

    /** Signs the user out everywhere: every token issued so far stops working. */
    @Transactional
    public void logout(String email) {
        User user = requireUser(email);
        user.revokeAllSessions();
        userRepository.save(user);
        auditService.recordIndependently(user.getEmail(), user.getRole().name(), "LOGOUT", "User", user.getId(),
                "All sessions revoked");
    }

    /**
     * Changes the signed-in user's password. All existing sessions are revoked; the returned
     * token keeps the current session signed in.
     *
     * @throws InvalidRequestException if the current password is wrong.
     */
    @Transactional
    public AuthResponse changePassword(String email, ChangePasswordRequest request) {
        User user = requireUser(email);
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new InvalidRequestException("Current password is incorrect.");
        }
        user.changePasswordHash(passwordEncoder.encode(request.getNewPassword()), LocalDateTime.now());
        User saved = userRepository.save(user);
        auditService.recordIndependently(saved.getEmail(), saved.getRole().name(), "PASSWORD_CHANGED", "User", saved.getId(),
                "Changed by the user; other sessions revoked");
        return issueToken(saved);
    }

    /**
     * Starts a password reset by emailing a verification code. The response is the same whether
     * or not the account exists, so this cannot be used to discover accounts.
     */
    @Transactional
    public String requestPasswordReset(ForgotPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        userRepository.findByEmailIgnoreCase(email)
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()) && Boolean.TRUE.equals(u.getIsEmailVerified()))
                // Over the per-email cap: send nothing, but give the same answer (no account discovery).
                .filter(u -> otpService.canSendCode(email, OTP_PASSWORD_RESET))
                .ifPresent(user -> {
                    otpService.generateAndSendOtp(email, OTP_PASSWORD_RESET);
                    auditService.recordIndependently(email, user.getRole().name(), "PASSWORD_RESET_REQUESTED", "User",
                            user.getId(), null);
                });
        return FORGOT_PASSWORD_MESSAGE;
    }

    /**
     * Completes a password reset with the emailed code. Clears any lockout and revokes all sessions.
     *
     * @throws InvalidRequestException if the code is wrong or expired.
     */
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(email)
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                .orElseThrow(() -> new InvalidRequestException("Invalid or expired verification code."));
        otpService.verifyOtp(email, request.getOtpCode(), OTP_PASSWORD_RESET);
        user.changePasswordHash(passwordEncoder.encode(request.getNewPassword()), LocalDateTime.now());
        userRepository.save(user);
        auditService.recordIndependently(email, user.getRole().name(), "PASSWORD_RESET", "User", user.getId(),
                "Reset with emailed code; all sessions revoked");
    }

    /**
     * The supplier company linked to a supplier portal account.
     *
     * @throws InvalidRequestException if the account is not linked to a supplier.
     */
    @Transactional(readOnly = true)
    public Long getLinkedSupplierId(String email) {
        User user = userRepository.findByEmailIgnoreCase(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));
        if (user.getSupplierId() == null) {
            throw new InvalidRequestException("This account is not linked to a supplier.");
        }
        return user.getSupplierId();
    }

    /** The customer company linked to a customer portal account, if any. */
    @Transactional(readOnly = true)
    public Optional<Long> getLinkedCustomerId(String email) {
        return Optional.ofNullable(requireUser(email).getCustomerId());
    }

    /** Links a customer portal account to its customer company (done on the first portal order). */
    @Transactional
    public void linkCustomer(String email, Long customerId) {
        User user = requireUser(email);
        if (user.getRole() != Role.ROLE_CUSTOMER) {
            throw new InvalidRequestException("Only customer accounts can be linked to a customer.");
        }
        user.setCustomerId(customerId);
        userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse getCurrentUser(String email) {
        User user = userRepository.findByEmailIgnoreCase(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        return issueToken(user);
    }

    private User requireUser(String email) {
        return userRepository.findByEmailIgnoreCase(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));
    }

    /** Issues a token bound to the user's current token version. */
    private AuthResponse issueToken(User user) {
        String token = jwtTokenProvider.generateToken(user.getEmail(), user.getRole().name(), user.getFullName(),
                user.getTokenVersion() != null ? user.getTokenVersion() : 0);
        return mapToAuthResponse(user, token);
    }

    private AuthResponse mapToAuthResponse(User user, String token) {
        return AuthResponse.builder()
                .accessToken(token)
                .tokenType("Bearer")
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole().name())
                .companyName(user.getCompanyName())
                .expiresInMs(jwtTokenProvider.getExpirationMs())
                .supplierId(user.getSupplierId())
                .build();
    }
}
