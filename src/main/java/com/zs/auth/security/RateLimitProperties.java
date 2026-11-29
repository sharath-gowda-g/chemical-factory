package com.zs.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Abuse limits for the sign-in and email-code endpoints ({@code app.security.rate-limit.*}).
 *
 * @param enabled                    master switch (off in the automated test profile)
 * @param loginsPerMinute            sign-in requests per client IP per minute
 * @param codeRequestsPer15Minutes   register / resend-code / forgot-password requests per IP per 15 minutes
 * @param codeChecksPer15Minutes     verify-code / reset-password requests per IP per 15 minutes
 * @param failedLoginsPerAccountAndIp wrong passwords for one account from one IP before that IP is paused
 *                                   for that account (other networks are unaffected)
 * @param failedLoginWindow          window for the previous limit
 */
@ConfigurationProperties(prefix = "app.security.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10") int loginsPerMinute,
        @DefaultValue("5") int codeRequestsPer15Minutes,
        @DefaultValue("10") int codeChecksPer15Minutes,
        @DefaultValue("5") int failedLoginsPerAccountAndIp,
        @DefaultValue("PT15M") Duration failedLoginWindow
) {
}
