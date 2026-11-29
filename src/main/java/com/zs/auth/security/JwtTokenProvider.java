package com.zs.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;

/**
 * Utility for generating, signing, parsing, and validating JSON Web Tokens (JWT).
 * <p>
 * The signing key and parser are built once at startup and are thread-safe, so validating a
 * token on every request does not re-derive the key.
 */
@Component
@EnableConfigurationProperties(JwtProperties.class)
public class JwtTokenProvider {

    private final SecretKey signingKey;
    private final JwtParser parser;
    private final long jwtExpirationMs;

    public JwtTokenProvider(JwtProperties properties) {
        this.signingKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.parser = Jwts.parser().verifyWith(signingKey).build();
        this.jwtExpirationMs = properties.expirationMs();
    }

    /** Claim holding the user's token version; see {@code User#getTokenVersion()}. */
    public static final String TOKEN_VERSION_CLAIM = "tv";

    /**
     * Generates a signed JWT token containing email, role, fullName and token-version claims.
     */
    public String generateToken(String email, String role, String fullName, int tokenVersion) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + jwtExpirationMs);

        return Jwts.builder()
                .subject(email.toLowerCase().trim())
                .claim("role", role)
                .claim("fullName", fullName)
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(signingKey)
                .compact();
    }

    /**
     * Parses and verifies a token.
     *
     * @return the claims, or empty if the token is invalid or expired
     */
    public Optional<Claims> parseValidClaims(String token) {
        try {
            return Optional.of(parser.parseSignedClaims(token).getPayload());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Token version carried by a token; tokens issued before versioning count as version 0. */
    public static int tokenVersionOf(Claims claims) {
        Integer version = claims.get(TOKEN_VERSION_CLAIM, Integer.class);
        return version != null ? version : 0;
    }

    /**
     * Extracts the subject (email) from a validated token.
     */
    public String getEmailFromToken(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        return claims.getSubject();
    }

    /**
     * Validates the token's cryptographic signature and expiration timestamp.
     */
    public boolean validateToken(String token) {
        try {
            parser.parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public long getExpirationMs() {
        return jwtExpirationMs;
    }
}
