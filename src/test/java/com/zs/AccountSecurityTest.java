package com.zs;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Account security end to end: lockout, session revocation (logout, password change/reset,
 * deactivation), password policy and audit trail.
 * <p>
 * Not transactional on purpose: failed sign-ins are recorded in their own transaction, which only
 * sees committed users. Each test creates uniquely named users and deletes them afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountSecurityTest {

    private static final String API = "/api/v1";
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
        adminToken = login("admin@chemicalfactory.com", "Admin@1234").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString().transform(this::token);
        runId = String.valueOf(System.nanoTime());
    }

    @AfterEach
    void cleanUp() {
        createdEmails.forEach(email -> userRepository.findByEmailIgnoreCase(email).ifPresent(userRepository::delete));
    }

    @Test
    @DisplayName("Five wrong passwords lock the account; the admin can unlock it")
    void lockoutAfterRepeatedFailures() throws Exception {
        long userId = createStaff("lock");
        String email = email("lock");

        for (int i = 0; i < 5; i++) {
            login(email, "WrongPass99").andExpect(status().isUnauthorized());
        }
        JsonNode locked = json(login(email, PASSWORD).andExpect(status().isLocked()));
        assertThat(locked.get("message").asText()).startsWith("Too many failed sign-in attempts");

        JsonNode summary = data(call(post(API + "/admin/users/" + userId + "/unlock"), adminToken, null).andExpect(status().isOk()));
        assertThat(summary.get("locked").asBoolean()).isFalse();
        login(email, PASSWORD).andExpect(status().isOk());

        JsonNode audit = data(call(get(API + "/admin/audit-log?actor=" + email + "&size=50"), adminToken, null)
                .andExpect(status().isOk()));
        assertThat(audit.get("content").findValuesAsText("action"))
                .contains("LOGIN_FAILED", "ACCOUNT_LOCKED", "LOGIN_REFUSED_LOCKED", "LOGIN_SUCCESS");
    }

    @Test
    @DisplayName("Login failures are 401 with one generic message (no account enumeration)")
    void loginFailures_areGeneric401() throws Exception {
        createStaff("generic");
        JsonNode wrongPassword = json(login(email("generic"), "WrongPass99").andExpect(status().isUnauthorized()));
        JsonNode unknownUser = json(login("nobody-" + runId + "@example.invalid", "whatever1").andExpect(status().isUnauthorized()));

        assertThat(wrongPassword.get("message").asText()).isEqualTo("Invalid email or password.");
        assertThat(unknownUser.get("message").asText()).isEqualTo(wrongPassword.get("message").asText());
    }

    @Test
    @DisplayName("Logout revokes every token issued to the user")
    void logoutRevokesTokens() throws Exception {
        createStaff("logout");
        String first = tokenOf(login(email("logout"), PASSWORD));
        String second = tokenOf(login(email("logout"), PASSWORD));
        call(get(API + "/products"), first, null).andExpect(status().isOk());

        call(post(API + "/auth/logout"), first, null).andExpect(status().isOk());

        call(get(API + "/products"), first, null).andExpect(status().isUnauthorized());
        call(get(API + "/products"), second, null).andExpect(status().isUnauthorized());
        call(get(API + "/products"), tokenOf(login(email("logout"), PASSWORD)), null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Changing the password requires the current one, revokes old tokens and returns a new one")
    void changePassword() throws Exception {
        createStaff("change");
        String oldToken = tokenOf(login(email("change"), PASSWORD));

        call(post(API + "/auth/change-password"), oldToken, Map.of("currentPassword", "Nope12345", "newPassword", "Brand9New9"))
                .andExpect(status().isBadRequest());
        call(post(API + "/auth/change-password"), oldToken, Map.of("currentPassword", PASSWORD, "newPassword", "short"))
                .andExpect(status().isBadRequest());

        String newToken = data(call(post(API + "/auth/change-password"), oldToken,
                Map.of("currentPassword", PASSWORD, "newPassword", "Brand9New9")).andExpect(status().isOk()))
                .get("accessToken").asText();

        call(get(API + "/products"), oldToken, null).andExpect(status().isUnauthorized());
        call(get(API + "/products"), newToken, null).andExpect(status().isOk());
        login(email("change"), PASSWORD).andExpect(status().isUnauthorized());
        login(email("change"), "Brand9New9").andExpect(status().isOk());
    }

    @Test
    @DisplayName("Forgot password gives the same answer for any email; the emailed code resets the password")
    void forgotAndResetPassword() throws Exception {
        createStaff("reset");
        String email = email("reset");
        String oldToken = tokenOf(login(email, PASSWORD));

        String known = json(call(post(API + "/auth/forgot-password"), null, Map.of("email", email)).andExpect(status().isOk()))
                .get("message").asText();
        String unknown = json(call(post(API + "/auth/forgot-password"), null, Map.of("email", "nobody-" + runId + "@x.test"))
                .andExpect(status().isOk())).get("message").asText();
        assertThat(unknown).isEqualTo(known);

        call(post(API + "/auth/reset-password"), null, Map.of("email", email, "otpCode", "000000", "newPassword", "Reset9Pass9"))
                .andExpect(status().isBadRequest());

        String code = otpVerificationRepository
                .findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(email, "PASSWORD_RESET")
                .orElseThrow().getOtpCode();
        call(post(API + "/auth/reset-password"), null, Map.of("email", email, "otpCode", code, "newPassword", "Reset9Pass9"))
                .andExpect(status().isOk());

        call(get(API + "/products"), oldToken, null).andExpect(status().isUnauthorized());
        login(email, "Reset9Pass9").andExpect(status().isOk());
    }

    @Test
    @DisplayName("Deactivation signs the user out and blocks sign-in; admins cannot deactivate themselves")
    void deactivateAndReactivate() throws Exception {
        long userId = createStaff("deact");
        String token = tokenOf(login(email("deact"), PASSWORD));

        JsonNode off = data(call(patch(API + "/admin/users/" + userId + "/status"), adminToken, Map.of("active", false))
                .andExpect(status().isOk()));
        assertThat(off.get("active").asBoolean()).isFalse();
        call(get(API + "/products"), token, null).andExpect(status().isUnauthorized());
        login(email("deact"), PASSWORD).andExpect(status().isUnauthorized());

        call(patch(API + "/admin/users/" + userId + "/status"), adminToken, Map.of("active", true)).andExpect(status().isOk());
        login(email("deact"), PASSWORD).andExpect(status().isOk());

        long adminId = userRepository.findByEmailIgnoreCase("admin@chemicalfactory.com").orElseThrow().getId();
        call(patch(API + "/admin/users/" + adminId + "/status"), adminToken, Map.of("active", false))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Weak passwords are rejected everywhere a password is set")
    void passwordPolicy() throws Exception {
        call(post(API + "/admin/users"), adminToken, Map.of("email", email("weak"), "password", "alllettersonly",
                "fullName", "Weak", "role", "ROLE_MANUFACTURER")).andExpect(status().isBadRequest());
        call(post(API + "/auth/register"), null, Map.of("email", email("weak2"), "password", "12345678",
                "fullName", "Weak")).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ helpers

    private String email(String tag) {
        return tag + "-" + runId + "@security.test";
    }

    private long createStaff(String tag) throws Exception {
        String email = email(tag);
        createdEmails.add(email);
        return data(call(post(API + "/admin/users"), adminToken, Map.of("email", email, "password", PASSWORD,
                "fullName", "Security " + tag, "role", "ROLE_MANUFACTURER")).andExpect(status().isCreated()))
                .get("id").asLong();
    }

    private ResultActions login(String email, String password) throws Exception {
        return call(post(API + "/auth/login"), null, Map.of("email", email, "password", password));
    }

    private String tokenOf(ResultActions login) throws Exception {
        return token(login.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String token(String body) {
        try {
            return objectMapper.readTree(body).get("data").get("accessToken").asText();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(req);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json(result).get("data");
    }
}
