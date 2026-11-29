package com.zs.auth.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Filter that intercepts incoming HTTP requests to validate JWT tokens and authenticate users.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final CustomUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            authenticate(request);
        } catch (Exception e) {
            logger.warn("Cannot set user authentication: " + e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Authenticates the request from a valid, non-revoked bearer token. A token issued before the
     * user's last logout, password change or deactivation carries an outdated token version and is
     * ignored, so the request continues unauthenticated (and protected endpoints return 401).
     */
    private void authenticate(HttpServletRequest request) {
        String jwt = resolveToken(request);
        Optional<Claims> claims = StringUtils.hasText(jwt) ? jwtTokenProvider.parseValidClaims(jwt) : Optional.empty();
        if (claims.isEmpty()) {
            return;
        }
        UserDetails userDetails = userDetailsService.loadUserByUsername(claims.get().getSubject());
        if (userDetails instanceof AppUserDetails app
                && app.getTokenVersion() != JwtTokenProvider.tokenVersionOf(claims.get())) {
            return;
        }
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
