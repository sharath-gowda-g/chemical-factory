package com.zs.auth;

import com.zs.auth.dto.*;
import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.auth.security.JwtTokenProvider;
import com.zs.auth.service.AuthService;
import com.zs.auth.service.LoginAttemptService;
import com.zs.auth.service.OtpService;
import com.zs.audit.service.AuditService;
import com.zs.common.exception.DuplicateResourceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private OtpService otpService;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Mock
    private AuditService auditService;

    @InjectMocks
    private AuthService authService;

    private User user;
    private RegisterRequest registerRequest;
    private LoginRequest loginRequest;

    @BeforeEach
    void setUp() {
        user = User.builder()
                .email("admin@chemicalfactory.com")
                .passwordHash("encodedPassword123")
                .fullName("Factory Admin")
                .role(Role.ROLE_MANUFACTURER)
                .isActive(true)
                .isEmailVerified(true)
                .build();
        user.setId(1L);

        registerRequest = RegisterRequest.builder()
                .email("newuser@chemicalfactory.com")
                .password("User@1234")
                .fullName("New User")
                .build();

        loginRequest = LoginRequest.builder()
                .email("admin@chemicalfactory.com")
                .password("Admin@1234")
                .build();
    }

    @Test
    @DisplayName("Should register new user and dispatch OTP")
    void register_success() {
        when(userRepository.findByEmailIgnoreCase("newuser@chemicalfactory.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("User@1234")).thenReturn("encodedPassword123");
        when(userRepository.save(any(User.class))).thenReturn(user);

        RegisterResponse response = authService.register(registerRequest);

        assertThat(response).isNotNull();
        assertThat(response.getEmail()).isEqualTo("newuser@chemicalfactory.com");
        assertThat(response.isOtpSent()).isTrue();
        verify(otpService, times(1)).generateAndSendOtp("newuser@chemicalfactory.com", "REGISTRATION");
    }

    @Test
    @DisplayName("Self-registration always creates a CUSTOMER account")
    void register_newUser_isAlwaysCustomer() {
        when(userRepository.findByEmailIgnoreCase("newuser@chemicalfactory.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("User@1234")).thenReturn("encodedPassword123");

        authService.register(registerRequest);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(Role.ROLE_CUSTOMER);
        assertThat(saved.getValue().getIsEmailVerified()).isFalse();
    }

    @Test
    @DisplayName("Re-registering an unverified account cannot change it to a staff role")
    void register_existingUnverifiedStaffAccount_isResetToCustomer() {
        User unverified = User.builder()
                .email("newuser@chemicalfactory.com")
                .passwordHash("old")
                .fullName("Old Name")
                .role(Role.ROLE_MANUFACTURER)
                .isActive(true)
                .isEmailVerified(false)
                .build();
        when(userRepository.findByEmailIgnoreCase("newuser@chemicalfactory.com")).thenReturn(Optional.of(unverified));
        when(passwordEncoder.encode("User@1234")).thenReturn("encodedPassword123");

        authService.register(registerRequest);

        assertThat(unverified.getRole()).isEqualTo(Role.ROLE_CUSTOMER);
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException if verified email already registered")
    void register_duplicateVerifiedEmail_throwsException() {
        when(userRepository.findByEmailIgnoreCase("newuser@chemicalfactory.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.register(registerRequest))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    @DisplayName("Should verify OTP and return JWT auth response")
    void verifyRegistrationOtp_success() {
        VerifyOtpRequest verifyReq = VerifyOtpRequest.builder()
                .email("admin@chemicalfactory.com")
                .otpCode("582914")
                .build();

        when(otpService.verifyOtp("admin@chemicalfactory.com", "582914", "REGISTRATION")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("admin@chemicalfactory.com")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenReturn(user);
        when(jwtTokenProvider.generateToken("admin@chemicalfactory.com", "ROLE_MANUFACTURER", "Factory Admin", 0))
                .thenReturn("mocked.jwt.token");
        when(jwtTokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.verifyRegistrationOtp(verifyReq);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("mocked.jwt.token");
        assertThat(response.getEmail()).isEqualTo("admin@chemicalfactory.com");
    }

    @Test
    @DisplayName("Should authenticate verified user and return JWT on login")
    void login_success() {
        Authentication auth = mock(Authentication.class);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(userRepository.findByEmailIgnoreCase("admin@chemicalfactory.com")).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateToken("admin@chemicalfactory.com", "ROLE_MANUFACTURER", "Factory Admin", 0))
                .thenReturn("mocked.jwt.token");
        when(jwtTokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.login(loginRequest);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("mocked.jwt.token");
        assertThat(response.getRole()).isEqualTo("ROLE_MANUFACTURER");
    }
}
