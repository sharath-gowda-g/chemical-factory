package com.zs.auth.service;

import com.zs.common.web.ClientIp;
import com.zs.common.ratelimit.RateLimiter;
import com.zs.common.exception.TooManyRequestsException;
import com.zs.auth.security.RateLimitProperties;
import com.zs.audit.service.AuditService;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Brute-force protection: after {@code app.security.max-failed-logins} consecutive failed sign-ins
 * an account is locked for {@code app.security.lockout-duration}.
 * <p>
 * Failures are recorded in their own transaction so they persist even though the sign-in request
 * itself fails.
 */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final UserRepository userRepository;
    private final AuditService auditService;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /** Account-wide lock threshold, counted across all networks (higher than the per-network pause). */
    @Value("${app.security.max-failed-logins:20}")
    private int maxFailedLogins;

    @Value("${app.security.lockout-duration:PT15M}")
    private Duration lockoutDuration;

    /**
     * Throws when this client IP has had too many wrong passwords for this account recently. The pause
     * applies only to that network, so an attacker cannot lock the real user out from elsewhere.
     */
    public void checkNotThrottled(String email) {
        if (!rateLimits.enabled()) {
            return;
        }
        RateLimiter.Decision decision = rateLimiter.peek(failureKey(email), rateLimits.failedLoginsPerAccountAndIp());
        if (!decision.allowed()) {
            throw new TooManyRequestsException("Too many failed sign-in attempts from this network. Try again in "
                    + Math.max(1, decision.retryAfterSeconds() / 60) + " minute(s).", decision.retryAfterSeconds());
        }
    }

    private static String failureKey(String email) {
        return "login-fail:" + email.toLowerCase() + ":" + ClientIp.current();
    }

    /**
     * Counts a failed sign-in: pauses this network for this account after a few failures, and locks the
     * account everywhere after many more.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(String email) {
        if (rateLimits.enabled()) {
            rateLimiter.hit(failureKey(email), Integer.MAX_VALUE, rateLimits.failedLoginWindow());
        }
        userRepository.findByEmailIgnoreCase(email).ifPresentOrElse(user -> {
            int attempts = (user.getFailedLoginAttempts() == null ? 0 : user.getFailedLoginAttempts()) + 1;
            if (attempts >= maxFailedLogins) {
                user.setLockedUntil(LocalDateTime.now().plus(lockoutDuration));
                user.setFailedLoginAttempts(0);
                auditService.recordIndependently(email, null, "ACCOUNT_LOCKED", "User", user.getId(),
                        "Locked for " + lockoutDuration.toMinutes() + " minutes after " + attempts + " failed sign-ins");
            } else {
                user.setFailedLoginAttempts(attempts);
            }
            userRepository.save(user);
            auditService.recordIndependently(email, null, "LOGIN_FAILED", "User", user.getId(),
                    "Wrong password (attempt " + attempts + " of " + maxFailedLogins + ")");
        }, () -> auditService.recordIndependently(email, null, "LOGIN_FAILED", "User", null, "Unknown account"));
    }

    /** Clears the failure count after a successful sign-in. */
    @Transactional
    public void recordSuccess(User user) {
        rateLimiter.reset(failureKey(user.getEmail()));
        if ((user.getFailedLoginAttempts() != null && user.getFailedLoginAttempts() > 0) || user.getLockedUntil() != null) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
        }
    }
}
