package com.zs.auth.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings bound from {@code app.jwt.*}.
 * <p>
 * The signing secret has no default and is validated at startup: the application refuses to start
 * without one, so a publicly known key can never be used by accident. Supply it via the
 * {@code JWT_SECRET} environment variable or the git-ignored {@code config/application-local.yml}.
 *
 * @param secret       HMAC-SHA256 signing key, at least 32 characters (256 bits).
 * @param expirationMs token lifetime in milliseconds (default 24 hours).
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank(message = "app.jwt.secret (env JWT_SECRET) must be set")
        @Size(min = 32, message = "app.jwt.secret must be at least 32 characters (256 bits)")
        String secret,

        @Positive
        @DefaultValue("86400000")
        long expirationMs
) {
}
