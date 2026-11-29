package com.zs.auth.service;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import com.zs.common.exception.TooManyRequestsException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.auth.model.OtpVerification;
import com.zs.auth.repository.OtpVerificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {

    private final OtpVerificationRepository otpVerificationRepository;
    private final EmailNotificationService emailNotificationService;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.security.otp-max-per-email:3}")
    private int maxCodesPerEmail = 3;

    @Value("${app.security.otp-window:PT15M}")
    private Duration codeWindow = Duration.ofMinutes(15);

    /**
     * True while fewer than the allowed number of codes of this type were sent to this address in the
     * current window. Check this before starting work that would send a code.
     */
    public boolean canSendCode(String email, String otpType) {
        return otpVerificationRepository.countByEmailIgnoreCaseAndOtpTypeAndCreatedAtAfter(
                email.trim().toLowerCase(), otpType, LocalDateTime.now().minus(codeWindow)) < maxCodesPerEmail;
    }

    private static final int OTP_EXPIRY_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 3;

    @Transactional
    public String generateAndSendOtp(String email, String otpType) {
        String normalizedEmail = email.trim().toLowerCase();
        String type = otpType != null ? otpType.trim().toUpperCase() : "REGISTRATION";

        // Cap codes per email address, so nobody can flood someone's inbox (or our email quota).
        if (!canSendCode(normalizedEmail, type)) {
            throw new TooManyRequestsException("Too many verification codes requested for this email. Try again in "
                    + codeWindow.toMinutes() + " minutes.", codeWindow.toSeconds());
        }

        // Generate 6-digit numeric OTP
        int number = secureRandom.nextInt(1_000_000);
        String otpCode = String.format("%06d", number);

        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(OTP_EXPIRY_MINUTES);

        OtpVerification otp = OtpVerification.builder()
                .email(normalizedEmail)
                .otpCode(otpCode)
                .otpType(type)
                .expiresAt(expiresAt)
                .isUsed(false)
                .attempts(0)
                .build();

        otpVerificationRepository.save(otp);

        // Dispatch via email service
        emailNotificationService.sendOtpEmail(normalizedEmail, otpCode, type);
        return otpCode;
    }

    @Transactional
    public boolean verifyOtp(String email, String otpCode, String otpType) {
        String normalizedEmail = email.trim().toLowerCase();
        String type = otpType != null ? otpType.trim().toUpperCase() : "REGISTRATION";
        String normalizedCode = otpCode != null ? otpCode.trim() : "";

        Optional<OtpVerification> optOtp = otpVerificationRepository
                .findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(normalizedEmail, type);

        if (optOtp.isEmpty()) {
            throw new InvalidRequestException("No active verification code found for " + normalizedEmail + ". Please request a new OTP.");
        }

        OtpVerification otp = optOtp.get();

        if (otp.getExpiresAt().isBefore(LocalDateTime.now())) {
            otp.setIsUsed(true);
            otpVerificationRepository.save(otp);
            throw new InvalidRequestException("Verification code has expired. Please request a fresh OTP.");
        }

        if (otp.getAttempts() >= MAX_ATTEMPTS) {
            otp.setIsUsed(true);
            otpVerificationRepository.save(otp);
            throw new InvalidRequestException("Maximum verification attempts exceeded. Please request a new OTP.");
        }

        if (!otp.getOtpCode().equals(normalizedCode)) {
            otp.setAttempts(otp.getAttempts() + 1);
            otpVerificationRepository.save(otp);
            int remaining = MAX_ATTEMPTS - otp.getAttempts();
            throw new InvalidRequestException("Invalid verification code. " + remaining + " attempts remaining.");
        }

        // Mark OTP as used
        otp.setIsUsed(true);
        otpVerificationRepository.save(otp);
        return true;
    }
}
