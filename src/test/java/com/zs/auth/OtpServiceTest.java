package com.zs.auth;

import com.zs.common.exception.InvalidRequestException;
import com.zs.auth.model.OtpVerification;
import com.zs.auth.repository.OtpVerificationRepository;
import com.zs.auth.service.EmailNotificationService;
import com.zs.auth.service.OtpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    @Mock
    private OtpVerificationRepository otpVerificationRepository;

    @Mock
    private EmailNotificationService emailNotificationService;

    @InjectMocks
    private OtpService otpService;

    private OtpVerification validOtp;

    @BeforeEach
    void setUp() {
        validOtp = OtpVerification.builder()
                .email("test@chemicalfactory.com")
                .otpCode("123456")
                .otpType("REGISTRATION")
                .expiresAt(LocalDateTime.now().plusMinutes(5))
                .isUsed(false)
                .attempts(0)
                .build();
    }

    @Test
    @DisplayName("Should generate and save OTP")
    void generateAndSendOtp_savesAndDispatches() {
        otpService.generateAndSendOtp("test@chemicalfactory.com", "REGISTRATION");

        verify(otpVerificationRepository, times(1)).save(any(OtpVerification.class));
        verify(emailNotificationService, times(1)).sendOtpEmail(eq("test@chemicalfactory.com"), anyString(), eq("REGISTRATION"));
    }

    @Test
    @DisplayName("Should verify valid OTP successfully")
    void verifyOtp_success() {
        when(otpVerificationRepository.findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(
                "test@chemicalfactory.com", "REGISTRATION"
        )).thenReturn(Optional.of(validOtp));

        boolean result = otpService.verifyOtp("test@chemicalfactory.com", "123456", "REGISTRATION");

        assertThat(result).isTrue();
        assertThat(validOtp.getIsUsed()).isTrue();
        verify(otpVerificationRepository, times(1)).save(validOtp);
    }

    @Test
    @DisplayName("Should throw exception for expired OTP")
    void verifyOtp_expired_throwsException() {
        validOtp.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(otpVerificationRepository.findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(
                "test@chemicalfactory.com", "REGISTRATION"
        )).thenReturn(Optional.of(validOtp));

        assertThatThrownBy(() -> otpService.verifyOtp("test@chemicalfactory.com", "123456", "REGISTRATION"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("Should throw exception for wrong OTP code")
    void verifyOtp_wrongCode_incrementsAttempts() {
        when(otpVerificationRepository.findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(
                "test@chemicalfactory.com", "REGISTRATION"
        )).thenReturn(Optional.of(validOtp));

        assertThatThrownBy(() -> otpService.verifyOtp("test@chemicalfactory.com", "999999", "REGISTRATION"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Invalid verification code");

        assertThat(validOtp.getAttempts()).isEqualTo(1);
    }
}
