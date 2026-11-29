package com.zs.auth;

import com.zs.auth.controller.AdminUserController;
import com.zs.auth.controller.AuthController;
import com.zs.auth.security.CustomUserDetailsService;
import com.zs.auth.security.JsonSecurityErrorHandler;
import com.zs.auth.security.JwtTokenProvider;
import com.zs.auth.security.SecurityConfig;
import com.zs.common.config.ClockConfig;
import com.zs.common.ratelimit.RateLimiter;
import com.zs.auth.service.AuthService;
import com.zs.auth.service.UserAdminService;
import com.zs.portal.controller.CustomerPortalController;
import com.zs.portal.service.CustomerPortalService;
import com.zs.product.controller.ProductController;
import com.zs.product.service.ProductService;
import com.zs.system.controller.SystemResetController;
import com.zs.supplierportal.controller.SupplierPortalController;
import com.zs.supplierportal.service.SupplierPortalService;
import com.zs.system.service.SystemResetService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the HTTP access policy declared in {@link SecurityConfig} against the real filter chain.
 * Services are mocked: this test is only about who may reach which endpoint.
 */
@WebMvcTest(controllers = {
        AuthController.class,
        AdminUserController.class,
        CustomerPortalController.class,
        ProductController.class,
        SystemResetController.class,
        SupplierPortalController.class
})
@Import({SecurityConfig.class, JsonSecurityErrorHandler.class, RateLimiter.class, ClockConfig.class})
class SecurityAccessRulesTest {

    private static final String VALID_PORTAL_ORDER = """
            {"companyName":"Apex","gstNumber":"29ABCDE1234F1Z5","email":"buyer@apex.com",
             "productId":1,"quantity":10}
            """;

    @Autowired
    private MockMvc mockMvc;

    // Dependencies of JwtAuthenticationFilter (no Authorization header is sent, so they are never consulted)
    @MockitoBean private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private CustomUserDetailsService customUserDetailsService;

    // Controller dependencies
    @MockitoBean private AuthService authService;
    @MockitoBean private UserAdminService userAdminService;
    @MockitoBean private CustomerPortalService customerPortalService;
    @MockitoBean private ProductService productService;
    @MockitoBean private SystemResetService systemResetService;
    @MockitoBean private SupplierPortalService supplierPortalService;

    @Nested
    @DisplayName("Anonymous caller")
    class Anonymous {

        @Test
        @DisplayName("gets 401 JSON on factory endpoints")
        void factoryEndpoint_returns401Json() throws Exception {
            mockMvc.perform(get("/api/v1/products"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.path").value("/api/v1/products"));
        }

        @Test
        @DisplayName("can read the public product catalog")
        void catalog_isPublic() throws Exception {
            mockMvc.perform(get("/api/v1/customer-portal/catalog"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("cannot place a portal order without signing in")
        void portalOrder_requiresLogin() throws Exception {
            mockMvc.perform(post("/api/v1/customer-portal/orders")
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_PORTAL_ORDER))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("can reach the auth endpoints")
        void authEndpoints_arePublic() throws Exception {
            // Empty body passes security and is rejected by validation, proving the endpoint is reachable.
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("cannot open the supplier portal")
        void supplierPortal_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/supplier-portal/purchase-orders"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("cannot reset the system")
        void reset_returns401() throws Exception {
            mockMvc.perform(post("/api/v1/system/reset"))
                    .andExpect(status().isUnauthorized());
            verify(systemResetService, never()).resetAllData();
        }
    }

    @Nested
    @DisplayName("Customer")
    @WithMockUser(roles = "CUSTOMER")
    class Customer {

        @Test
        @DisplayName("cannot open the supplier portal")
        void supplierPortal_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/supplier-portal/purchase-orders"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("gets 403 JSON on factory endpoints")
        void factoryEndpoint_returns403Json() throws Exception {
            mockMvc.perform(get("/api/v1/products"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("can place a portal order")
        void portalOrder_allowed() throws Exception {
            mockMvc.perform(post("/api/v1/customer-portal/orders")
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_PORTAL_ORDER))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("cannot reset the system")
        void reset_forbidden() throws Exception {
            mockMvc.perform(post("/api/v1/system/reset"))
                    .andExpect(status().isForbidden());
            verify(systemResetService, never()).resetAllData();
        }

        @Test
        @DisplayName("cannot manage users")
        void adminUsers_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/admin/users"))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Manufacturer (factory operator)")
    @WithMockUser(roles = "MANUFACTURER")
    class Manufacturer {

        @Test
        @DisplayName("cannot open the supplier portal")
        void supplierPortal_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/supplier-portal/purchase-orders"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("can use factory endpoints")
        void factoryEndpoint_allowed() throws Exception {
            mockMvc.perform(get("/api/v1/products"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("cannot place orders through the customer portal")
        void portalOrder_forbidden() throws Exception {
            mockMvc.perform(post("/api/v1/customer-portal/orders")
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_PORTAL_ORDER))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("cannot reset the system")
        void reset_forbidden() throws Exception {
            mockMvc.perform(post("/api/v1/system/reset"))
                    .andExpect(status().isForbidden());
            verify(systemResetService, never()).resetAllData();
        }

        @Test
        @DisplayName("cannot manage users")
        void adminUsers_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/admin/users"))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Admin")
    @WithMockUser(roles = "ADMIN")
    class Admin {

        @Test
        @DisplayName("cannot open the supplier portal")
        void supplierPortal_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/supplier-portal/purchase-orders"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("inherits factory access through the role hierarchy")
        void factoryEndpoint_allowed() throws Exception {
            mockMvc.perform(get("/api/v1/products"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("can reset the system")
        void reset_allowed() throws Exception {
            mockMvc.perform(post("/api/v1/system/reset"))
                    .andExpect(status().isOk());
            verify(systemResetService).resetAllData();
        }

        @Test
        @DisplayName("can list users")
        void adminUsers_allowed() throws Exception {
            mockMvc.perform(get("/api/v1/admin/users"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("gets 400 for an invalid user-creation payload")
        void createUser_validatesPayload() throws Exception {
            mockMvc.perform(post("/api/v1/admin/users")
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("Supplier")
    @WithMockUser(username = "orders@supplier.test", roles = "SUPPLIER")
    class Supplier {

        @Test
        @DisplayName("can see its purchase orders and profile")
        void supplierPortal_allowed() throws Exception {
            mockMvc.perform(get("/api/v1/supplier-portal/purchase-orders")).andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/supplier-portal/profile")).andExpect(status().isOk());
        }

        @Test
        @DisplayName("cannot use factory endpoints")
        void factoryEndpoint_forbidden() throws Exception {
            mockMvc.perform(get("/api/v1/products")).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("cannot place customer orders, manage users or reset the system")
        void otherAreas_forbidden() throws Exception {
            mockMvc.perform(post("/api/v1/customer-portal/orders")
                            .contentType(MediaType.APPLICATION_JSON).content(VALID_PORTAL_ORDER))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/users")).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/system/reset")).andExpect(status().isForbidden());
            verify(systemResetService, never()).resetAllData();
        }
    }
}
