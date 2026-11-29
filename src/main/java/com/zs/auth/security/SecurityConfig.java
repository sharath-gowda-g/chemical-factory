package com.zs.auth.security;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security 6 configuration: stateless JWT authentication plus role-based authorization.
 *
 * <h2>Access policy</h2>
 * All authorization rules live in {@link #filterChain} so the whole policy can be reviewed in one place.
 * <table>
 *   <tr><th>Area</th><th>Who</th></tr>
 *   <tr><td>Static UI, Swagger, auth endpoints, product catalog, health probes</td><td>Public</td></tr>
 *   <tr><td>{@code POST /api/v1/customer-portal/orders}</td><td>CUSTOMER</td></tr>
 *   <tr><td>{@code /api/v1/supplier-portal/**}</td><td>SUPPLIER</td></tr>
 *   <tr><td>{@code /api/v1/admin/**}, {@code /api/v1/system/**}</td><td>ADMIN</td></tr>
 *   <tr><td>Every other {@code /api/**} endpoint (factory operations)</td><td>MANUFACTURER</td></tr>
 * </table>
 * {@link #roleHierarchy()} makes ADMIN inherit everything MANUFACTURER can do.
 * Any request not matched above is denied by default.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    static final String ADMIN = "ADMIN";
    static final String MANUFACTURER = "MANUFACTURER";
    static final String CUSTOMER = "CUSTOMER";
    static final String SUPPLIER = "SUPPLIER";

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JsonSecurityErrorHandler securityErrorHandler;
    private final RateLimitFilter rateLimitFilter;

    /**
     * Content-Security-Policy for the bundled pages: scripts, styles, API calls and frames only from this
     * server (plus Google Fonts). Even if a script-injection bug slipped in, it could not load code from,
     * or send data to, another site. 'unsafe-inline' remains for scripts because the pages still use
     * inline event handlers; moving those into script files would allow removing it.
     */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self' 'unsafe-inline'",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src 'self' https://fonts.gstatic.com data:",
            "img-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    /*
     * Both filters run inside the security chain (see filterChain). Spring Boot would also register any
     * Filter bean with the servlet container, running it a second time per request (and counting every
     * rate-limited request twice), so that automatic registration is switched off.
     */
    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter filter) {
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }

    /**
     * An administrator can do everything a manufacturer (factory operator) can.
     * Customers and suppliers are deliberately outside the hierarchy.
     */
    @Bean
    public RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix()
                .role(ADMIN).implies(MANUFACTURER)
                .build();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless JWT API, no cookies
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy("camera=(), microphone=(), geolocation=(), payment=()"))
                        .frameOptions(frame -> frame.deny()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler))
                .authorizeHttpRequests(auth -> auth
                        // --- Public: static UI and API documentation ---
                        .requestMatchers(
                                "/", "/login.html", "/index.html", "/customer-portal.html", "/supplier-portal.html",
                                "/css/**", "/js/**", "/favicon.ico",
                                "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**",
                                "/error"
                        ).permitAll()

                        // --- Public: health probes for load balancers / orchestrators (no details exposed) ---
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()

                        // --- Authentication: session management needs a signed-in user; the rest is public ---
                        .requestMatchers("/api/v1/auth/logout", "/api/v1/auth/change-password").authenticated()
                        .requestMatchers("/api/v1/auth/**").permitAll()

                        // --- Customer portal ---
                        .requestMatchers(HttpMethod.GET, "/api/v1/customer-portal/catalog").permitAll()
                        .requestMatchers("/api/v1/customer-portal/**").hasRole(CUSTOMER)

                        // --- Supplier portal: a supplier sees only its own purchase orders ---
                        .requestMatchers("/api/v1/supplier-portal/**").hasRole(SUPPLIER)

                        // --- Administration: user management and destructive system operations ---
                        .requestMatchers("/api/v1/admin/**", "/api/v1/system/**").hasRole(ADMIN)

                        // --- Factory operations (ADMIN inherits via role hierarchy) ---
                        .requestMatchers("/api/**").hasRole(MANUFACTURER)

                        // --- Default deny ---
                        .anyRequest().denyAll()
                )
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
