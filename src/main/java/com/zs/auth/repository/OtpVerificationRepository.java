package com.zs.auth.repository;

import com.zs.auth.model.OtpVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface OtpVerificationRepository extends JpaRepository<OtpVerification, Long> {

    Optional<OtpVerification> findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(
            String email, String otpType
    );

    void deleteByExpiresAtBefore(LocalDateTime cutoff);

    long countByEmailIgnoreCaseAndOtpTypeAndCreatedAtAfter(String email, String otpType, LocalDateTime since);
}
