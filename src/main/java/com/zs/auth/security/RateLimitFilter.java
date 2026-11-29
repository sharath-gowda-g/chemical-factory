package com.zs.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zs.common.ratelimit.RateLimiter;
import com.zs.common.response.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

/**
 * Per-client-IP limits on the public authentication endpoints, applied before any work is done:
 * sign-in, and the endpoints that send or check emailed codes. Exceeding a limit returns 429 with a
 * Retry-After header.
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String AUTH = "/api/v1/auth/";
    private static final Duration FIFTEEN_MINUTES = Duration.ofMinutes(15);

    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    private record Rule(String bucket, int limit, Duration window) {
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = properties.enabled() && "POST".equalsIgnoreCase(request.getMethod()) ? ruleFor(request.getRequestURI()) : null;
        if (rule != null) {
            RateLimiter.Decision decision = rateLimiter.hit(rule.bucket() + ":" + request.getRemoteAddr(), rule.limit(), rule.window());
            if (!decision.allowed()) {
                reject(request, response, decision.retryAfterSeconds());
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private Rule ruleFor(String uri) {
        if (!uri.startsWith(AUTH)) {
            return null;
        }
        Map<String, Rule> rules = Map.of(
                "login", new Rule("login", properties.loginsPerMinute(), Duration.ofMinutes(1)),
                "register", new Rule("code-send", properties.codeRequestsPer15Minutes(), FIFTEEN_MINUTES),
                "resend-otp", new Rule("code-send", properties.codeRequestsPer15Minutes(), FIFTEEN_MINUTES),
                "forgot-password", new Rule("code-send", properties.codeRequestsPer15Minutes(), FIFTEEN_MINUTES),
                "verify-otp", new Rule("code-check", properties.codeChecksPer15Minutes(), FIFTEEN_MINUTES),
                "reset-password", new Rule("code-check", properties.codeChecksPer15Minutes(), FIFTEEN_MINUTES));
        return rules.get(uri.substring(AUTH.length()));
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.builder()
                .success(false)
                .status(HttpStatus.TOO_MANY_REQUESTS.value())
                .error(HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase())
                .message("Too many attempts. Please wait " + retryAfterSeconds + " seconds and try again.")
                .path(request.getRequestURI())
                .build());
    }
}
