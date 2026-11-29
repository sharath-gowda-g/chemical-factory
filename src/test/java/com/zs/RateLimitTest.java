package com.zs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zs.auth.repository.OtpVerificationRepository;
import com.zs.auth.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Abuse protection with rate limiting switched on: per-IP limits on the auth endpoints, the
 * per-account-and-network pause for wrong passwords, the per-email cap on emailed codes, and the
 * security headers. Each test uses its own simulated client IPs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.security.rate-limit.enabled=true",
        "app.security.rate-limit.logins-per-minute=6",
        "app.security.rate-limit.code-requests-per15-minutes=5",
        "app.security.rate-limit.failed-logins-per-account-and-ip=3",
        "app.security.max-failed-logins=20",
        "app.security.otp-max-per-email=3"
})
class RateLimitTest {

    private static final AtomicInteger IP = new AtomicInteger(1);
    private static final String PASSWORD = "Factory1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private OtpVerificationRepository otpVerificationRepository;

    private final List<String> createdEmails = new ArrayList<>();
    private String adminToken;
    private String runId;

    @BeforeEach
    void setUp() throws Exception {
        runId = String.valueOf(System.nanoTime());
        String body = login(newIp(), "admin@chemicalfactory.com", "Admin@1234").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        adminToken = objectMapper.readTree(body).get("data").get("accessToken").asText();
    }

    @AfterEach
    void cleanUp() {
        createdEmails.forEach(email -> userRepository.findByEmailIgnoreCase(email).ifPresent(userRepository::delete));
    }

    @Test
    @DisplayName("Sign-in is limited per client IP; other IPs are unaffected")
    void loginLimitedPerIp() throws Exception {
        String ip = newIp();
        // Different accounts each time, so only the per-IP limit (6/min here) is in play.
        for (int i = 0; i < 6; i++) {
            login(ip, "nobody-" + i + "-" + runId + "@x.test", "whatever1").andExpect(status().isUnauthorized());
        }
        login(ip, "nobody-7-" + runId + "@x.test", "whatever1")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        login(newIp(), "nobody-8-" + runId + "@x.test", "whatever1").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Wrong passwords pause only the attacker's network; the real user can still sign in elsewhere")
    void wrongPasswordsPauseOnlyThatNetwork() throws Exception {
        String email = createStaff("victim");
        String attacker = newIp();

        for (int i = 0; i < 3; i++) {
            login(attacker, email, "WrongPass99").andExpect(status().isUnauthorized());
        }
        String message = objectMapper.readTree(login(attacker, email, PASSWORD)
                .andExpect(status().isTooManyRequests()).andReturn().getResponse().getContentAsString())
                .get("message").asText();
        assertThat(message).contains("from this network");

        login(newIp(), email, PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Requests for emailed codes are limited per IP and capped per email address")
    void emailCodeLimits() throws Exception {
        String email = createStaff("codes");

        // Per email: only 3 codes are sent, but the answer stays identical (no account discovery).
        for (int i = 0; i < 4; i++) {
            call(post("/api/v1/auth/forgot-password"), newIp(), Map.of("email", email)).andExpect(status().isOk());
        }
        long codes = otpVerificationRepository.countByEmailIgnoreCaseAndOtpTypeAndCreatedAtAfter(
                email, "PASSWORD_RESET", LocalDateTime.now().minusHours(1));
        assertThat(codes).isEqualTo(3);

        // Per IP: the 6th request from one address is refused.
        String ip = newIp();
        for (int i = 0; i < 5; i++) {
            call(post("/api/v1/auth/forgot-password"), ip, Map.of("email", "spam-" + i + "-" + runId + "@x.test"))
                    .andExpect(status().isOk());
        }
        call(post("/api/v1/auth/forgot-password"), ip, Map.of("email", "spam-x-" + runId + "@x.test"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Pages are served with security headers")
    void securityHeaders() throws Exception {
        mockMvc.perform(get("/login.html").with(r -> { r.setRemoteAddr(newIp()); return r; }))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("connect-src 'self'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().exists("Permissions-Policy"));
    }

    // ------------------------------------------------------------------ helpers

    private static String newIp() {
        int n = IP.getAndIncrement();
        return "10.77." + (n / 250) + "." + (n % 250 + 1);
    }

    private String createStaff(String tag) throws Exception {
        String email = tag + "-" + runId + "@ratelimit.test";
        createdEmails.add(email);
        call(post("/api/v1/admin/users"), newIp(), Map.of("email", email, "password", PASSWORD,
                "fullName", "Rate " + tag, "role", "ROLE_MANUFACTURER"))
                .andExpect(status().isCreated());
        return email;
    }

    private ResultActions login(String ip, String email, String password) throws Exception {
        return call(post("/api/v1/auth/login"), ip, Map.of("email", email, "password", password));
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                               String ip, Object body) throws Exception {
        req.with(r -> { r.setRemoteAddr(ip); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        if (adminToken != null) {
            req.header("Authorization", "Bearer " + adminToken);
        }
        return mockMvc.perform(req);
    }
}
