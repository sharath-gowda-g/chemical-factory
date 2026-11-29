package com.zs.auth.service;

import com.zs.auth.dto.*;
import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.auth.security.JwtTokenProvider;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        otpService.generateAndSendOtp(email, "REGISTRATION");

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
        otpService.verifyOtp(email, request.getOtpCode(), "REGISTRATION");

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        user.setIsEmailVerified(true);
        user.setIsActive(true);
        User saved = userRepository.save(user);

        log.info("Email verified successfully for user: {}", email);

        String token = jwtTokenProvider.generateToken(saved.getEmail(), saved.getRole().name(), saved.getFullName());
        return mapToAuthResponse(saved, token);
    }

    @Transactional
    public RegisterResponse resendRegistrationOtp(SendOtpRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        if (Boolean.TRUE.equals(user.getIsEmailVerified())) {
            throw new InvalidRequestException("Account is already verified. Please sign in.");
        }

        otpService.generateAndSendOtp(email, "REGISTRATION");

        return RegisterResponse.builder()
                .email(email)
                .message("A fresh verification code has been dispatched to " + email)
                .otpSent(true)
                .expiresInSeconds(300L)
                .build();
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        // Verify credentials first. Unknown email and wrong password both surface as the same
        // BadCredentialsException (HTTP 401) so the endpoint cannot be used to discover accounts.
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.getPassword()));

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!Boolean.TRUE.equals(user.getIsEmailVerified())) {
            throw new InvalidRequestException("Email address is not verified. Please verify your OTP to activate account.");
        }

        String token = jwtTokenProvider.generateToken(user.getEmail(), user.getRole().name(), user.getFullName());
        return mapToAuthResponse(user, token);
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

    @Transactional(readOnly = true)
    public AuthResponse getCurrentUser(String email) {
        User user = userRepository.findByEmailIgnoreCase(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        String token = jwtTokenProvider.generateToken(user.getEmail(), user.getRole().name(), user.getFullName());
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
