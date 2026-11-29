package com.zs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end contract test through the real HTTP stack: JWT login, security filter chain,
 * controllers, services, JPA and PostgreSQL (isolated test database).
 * <p>
 * It pins the observable behaviour of the API (status codes, JSON fields and exact costing
 * numbers) so that internal refactoring can be verified not to change functionality.
 * Each test runs in a transaction that is rolled back afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiEndToEndContractTest {

    private static final String API = "/api/v1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String adminToken;
    private String customerToken;
    private String runId;

    @BeforeEach
    void login() throws Exception {
        adminToken = loginAs("admin@chemicalfactory.com", "Admin@1234");
        customerToken = loginAs("customer@apexpharma.com", "Customer@1234");
        runId = String.valueOf(System.nanoTime()).substring(7);
    }

    @Test
    @DisplayName("Full lifecycle: multi-tier projected costing, MRP, receiving, QC release, FIFO dispatch and realized P&L")
    void fullLifecycle_costsAndStatesMatchContract() throws Exception {
        long productId = id(adminPost("/products", Map.of(
                "code", "E2E-HCL-" + runId, "name", "Hydrochloric Acid 37% E2E",
                "unitOfMeasure", "LITER", "rawMaterialCost", 8, "productionCost", 4,
                "standardCost", 12, "benchmarkSellingPrice", 18), 201));
        long customerId = id(adminPost("/customers", Map.of(
                "customerCode", "E2E-CUST-" + runId, "name", "E2E Pharma", "email", "e2e@pharma.test",
                "address", "1 Test Road"), 201));
        long supplierId = id(adminPost("/suppliers", Map.of(
                "supplierCode", "E2E-SUPP-" + runId, "name", "E2E Acids"), 201));

        // Older lot: 100 L @ ₹8, received and released by QC.
        long po1 = id(adminPost("/purchase-orders", Map.of(
                "poNumber", "E2E-PO1-" + runId, "supplierId", supplierId, "productId", productId,
                "orderedQuantity", 100, "unitPrice", 8), 201));
        JsonNode lot1 = data(adminPost("/inventory/receive", Map.of("purchaseOrderId", po1), 201));
        assertThat(lot1.get("status").asText()).isEqualTo("QUARANTINE");
        assertThat(lot1.get("location").asText()).isEqualTo("Quarantine Warehouse Zone");
        assertThat(lot1.get("lotNumber").asText()).isEqualTo("LOT-E2E-HCL-" + runId + "-E2E-PO1-" + runId);
        JsonNode qc1 = data(adminPost("/qc-inspections", Map.of(
                "materialLotId", lot1.get("id").asLong(), "status", "PASSED",
                "purityPercentage", 37.2, "phValue", 1.1, "inspector", "QC"), 201));
        assertThat(qc1.get("certificateOfAnalysisNumber").asText())
                .isEqualTo("COA-QC-E2E-HCL-" + runId + "-E2E-PO1-" + runId);

        // Sales order 500 L @ ₹18 with only 100 L released.
        JsonNode so = data(adminPost("/sales-orders", Map.of(
                "orderNumber", "E2E-SO-" + runId, "customerId", customerId, "productId", productId,
                "orderedQuantity", 500, "unitPrice", 18), 201));
        long soId = so.get("id").asLong();
        assertThat(so.get("status").asText()).isEqualTo("CONFIRMED");
        assertMoney(so, "totalAmount", "9000");

        // Newer lot: 400 L @ ₹9, still in quarantine.
        long po2 = id(adminPost("/purchase-orders", Map.of(
                "poNumber", "E2E-PO2-" + runId, "supplierId", supplierId, "productId", productId,
                "orderedQuantity", 400, "unitPrice", 9), 201));
        JsonNode lot2 = data(adminPost("/inventory/receive", Map.of("purchaseOrderId", po2), 201));

        // MRP: 500 required vs 100 released -> 400 shortage.
        JsonNode mrp = data(adminGet("/material-requirements/" + soId, 200)).get(0);
        assertMoney(mrp, "currentStockQuantity", "100");
        assertMoney(mrp, "shortageQuantity", "400");
        assertThat(mrp.get("status").asText()).isEqualTo("PURCHASE_REQUISITION_RAISED");

        // Projected costing (README example): 100 @ (8+4) ready stock + 400 @ (9+4) quarantine.
        JsonNode projected = data(adminGet("/costing/sales-orders/" + soId, 200));
        assertMoney(projected, "totalRevenue", "9000");
        assertMoney(projected, "totalRawMaterialCost", "4400");
        assertMoney(projected, "totalProductionCost", "2000");
        assertMoney(projected, "totalCogs", "6400");
        assertMoney(projected, "blendedUnitCost", "12.80");
        assertMoney(projected, "totalGrossProfit", "2600");
        assertMoney(projected, "profitMarginPercentage", "28.89");
        assertMoney(projected, "availableStockQuantity", "100");
        assertMoney(projected, "shortageQuantity", "0");
        assertThat(projected.get("tiers")).hasSize(2);
        assertThat(projected.get("tiers").get(0).get("tierName").asText()).startsWith("Ready Stock (");
        assertThat(projected.get("tiers").get(1).get("tierName").asText()).startsWith("Quarantine Stock (");

        // Sales order view shows the same live projection.
        JsonNode soView = data(adminGet("/sales-orders/" + soId, 200));
        assertMoney(soView, "totalCost", "6400");
        assertMoney(soView, "grossProfit", "2600");

        // Dispatch is blocked until enough stock is QC-released.
        JsonNode blocked = error(adminPostRaw("/sales-orders/" + soId + "/deliver", null).andExpect(status().isConflict()));
        assertThat(blocked.get("message").asText()).contains("Insufficient released stock");

        adminPost("/qc-inspections", Map.of("materialLotId", lot2.get("id").asLong(), "status", "PASSED"), 201);

        JsonNode product = data(adminGet("/products/" + productId, 200));
        assertMoney(product, "availableStock", "500");
        assertMoney(product, "quarantineStock", "0");
        assertMoney(product, "totalStock", "500");

        // Dispatch: FIFO consumes both lots; realized P&L committed.
        JsonNode delivered = data(adminPost("/sales-orders/" + soId + "/deliver", null, 200));
        assertThat(delivered.get("status").asText()).isEqualTo("DELIVERED");
        assertMoney(delivered, "totalCost", "6400");
        assertMoney(delivered, "unitCost", "12.80");
        assertMoney(delivered, "grossProfit", "2600");
        assertMoney(delivered, "profitMarginPercentage", "28.89");

        JsonNode consumed1 = data(adminGet("/inventory/lots/" + lot1.get("id").asLong(), 200));
        assertThat(consumed1.get("status").asText()).isEqualTo("CONSUMED");
        assertMoney(consumed1, "quantity", "0");
        assertThat(consumed1.get("location").asText()).isEqualTo("Dispatched / Consumed for E2E-SO-" + runId);

        // Realized costing for the delivered order.
        JsonNode realized = data(adminGet("/costing/sales-orders/" + soId, 200));
        assertMoney(realized, "totalCogs", "6400");
        assertMoney(realized, "totalGrossProfit", "2600");
        assertMoney(realized, "totalRawMaterialCost", "4400");
        assertThat(realized.get("tiers")).hasSize(2);

        // MRP is closed and the order drops out of the open-shortage list.
        JsonNode closed = data(adminGet("/material-requirements/" + soId, 200)).get(0);
        assertThat(closed.get("status").asText()).isEqualTo("STOCK_ALLOCATED");
        assertMoney(closed, "shortageQuantity", "0");
        for (JsonNode open : data(adminGet("/material-requirements", 200))) {
            assertThat(open.get("salesOrderId").asLong()).isNotEqualTo(soId);
        }

        // A delivered order cannot be dispatched twice.
        JsonNode twice = error(adminPostRaw("/sales-orders/" + soId + "/deliver", null).andExpect(status().isConflict()));
        assertThat(twice.get("message").asText()).contains("already delivered");
    }

    @Test
    @DisplayName("Customer portal: public catalog, benchmark pricing, GSTIN customer matching")
    void customerPortal_contract() throws Exception {
        long productId = id(adminPost("/products", Map.of(
                "code", "E2E-NAOH-" + runId, "name", "Caustic Soda E2E", "unitOfMeasure", "KG",
                "rawMaterialCost", 16, "productionCost", 7, "standardCost", 23,
                "benchmarkSellingPrice", 32, "rawMaterialsDescription", "Brine"), 201));

        JsonNode catalogItem = null;
        for (JsonNode p : data(mockMvc.perform(get(API + "/customer-portal/catalog")).andExpect(status().isOk()))) {
            if (p.get("id").asLong() == productId) {
                catalogItem = p;
            }
        }
        assertThat(catalogItem).as("new product appears in public catalog").isNotNull();
        assertThat(catalogItem.get("code").asText()).isEqualTo("E2E-NAOH-" + runId);
        assertThat(catalogItem.get("name").asText()).isEqualTo("Caustic Soda E2E");
        assertThat(catalogItem.get("unitOfMeasure").asText()).isEqualTo("KG");
        assertThat(catalogItem.get("rawMaterialsDescription").asText()).isEqualTo("Brine");
        assertMoney(catalogItem, "benchmarkSellingPrice", "32");
        assertMoney(catalogItem, "standardCost", "23");

        String gst = "29E2E" + runId;
        Map<String, Object> order = Map.of("companyName", "E2E Buyer Ltd", "gstNumber", gst,
                "email", "buyer-" + runId + "@e2e.test", "productId", productId, "quantity", 10);

        JsonNode first = data(perform(post(API + "/customer-portal/orders"), customerToken, order).andExpect(status().isCreated()));
        assertMoney(first, "unitPrice", "32");
        assertMoney(first, "totalAmount", "320");
        assertThat(first.get("status").asText()).isEqualTo("CONFIRMED");

        JsonNode second = data(perform(post(API + "/customer-portal/orders"), customerToken, order).andExpect(status().isCreated()));
        assertThat(second.get("customerCode").asText())
                .as("same GSTIN reuses the auto-registered customer")
                .isEqualTo(first.get("customerCode").asText());
        assertThat(first.get("customerCode").asText()).startsWith("CUST-" + gst.substring(0, 6).toUpperCase());
    }

    @Test
    @DisplayName("Error contract: validation/malformed 400, not found 404, duplicate 409")
    void errorResponses_contract() throws Exception {
        JsonNode invalid = error(perform(post(API + "/products"), adminToken, Map.of())
                .andExpect(status().isBadRequest()));
        assertThat(invalid.get("validationErrors").has("code")).isTrue();
        assertThat(invalid.get("validationErrors").has("name")).isTrue();

        JsonNode missing = error(perform(get(API + "/products/999999999"), adminToken, null)
                .andExpect(status().isNotFound()));
        assertThat(missing.get("status").asInt()).isEqualTo(404);
        assertThat(missing.get("path").asText()).isEqualTo(API + "/products/999999999");

        Map<String, Object> product = Map.of("code", "E2E-DUP-" + runId, "name", "Dup");
        adminPost("/products", product, 201);
        perform(post(API + "/products"), adminToken, product).andExpect(status().isConflict());

        JsonNode malformed = error(mockMvc.perform(post(API + "/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest()));
        assertThat(malformed.get("message").asText()).isEqualTo("Malformed or unreadable request body.");

        error(perform(get(API + "/products/not-a-number"), adminToken, null).andExpect(status().isBadRequest()));
        error(perform(get(API + "/no-such-endpoint"), adminToken, null).andExpect(status().isNotFound()));
    }

    @Test
    @DisplayName("Login failures are 401 with one generic message (no account enumeration)")
    void loginFailures_areGeneric401() throws Exception {
        JsonNode wrongPassword = error(perform(post(API + "/auth/login"), null,
                Map.of("email", "admin@chemicalfactory.com", "password", "wrong-password"))
                .andExpect(status().isUnauthorized()));
        JsonNode unknownUser = error(perform(post(API + "/auth/login"), null,
                Map.of("email", "nobody-" + runId + "@example.invalid", "password", "whatever1"))
                .andExpect(status().isUnauthorized()));

        assertThat(wrongPassword.get("message").asText()).isEqualTo("Invalid email or password.");
        assertThat(unknownUser.get("message").asText()).isEqualTo(wrongPassword.get("message").asText());
    }

    @Test
    @DisplayName("Admin reset clears operational data and re-seeds the 8-chemical catalog")
    void systemReset_contract() throws Exception {
        adminPost("/products", Map.of("code", "E2E-RESET-" + runId, "name", "Temp"), 201);

        long supplierId = id(adminPost("/suppliers", Map.of("supplierCode", "E2E-RS-" + runId, "name", "Reset Supplier"), 201));
        String supplierEmail = "reset-" + runId + "@supplier.test";
        adminPost("/admin/users", Map.of("email", supplierEmail, "password", "Supplier@1234", "fullName", "R",
                "role", "ROLE_SUPPLIER", "supplierId", supplierId), 201);

        adminPost("/system/reset", null, 200);

        // Staff and customer accounts survive; supplier logins go with their suppliers.
        loginAs("admin@chemicalfactory.com", "Admin@1234");
        loginAs("customer@apexpharma.com", "Customer@1234");
        perform(post(API + "/auth/login"), null, Map.of("email", supplierEmail, "password", "Supplier@1234"))
                .andExpect(status().isUnauthorized());
        assertThat(data(adminGet("/suppliers", 200))).isEmpty();

        JsonNode products = data(adminGet("/products", 200));
        assertThat(products).hasSize(8);
        assertThat(data(adminGet("/sales-orders", 200))).isEmpty();
        assertThat(data(adminGet("/inventory/lots", 200))).isEmpty();
    }

    @Test
    @DisplayName("Supplier portal: a supplier sees only the purchase orders placed with it")
    void supplierPortal_showsOnlyOwnPurchaseOrders() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-SP-" + runId, "name", "Nitric Acid E2E",
                "rawMaterialCost", 24, "productionCost", 9), 201));
        long supplierA = id(adminPost("/suppliers", Map.of("supplierCode", "E2E-SA-" + runId, "name", "Alpha Acids",
                "email", "alpha-" + runId + "@supplier.test"), 201));
        long supplierB = id(adminPost("/suppliers", Map.of("supplierCode", "E2E-SB-" + runId, "name", "Beta Bases"), 201));

        long poA = id(adminPost("/purchase-orders", Map.of("poNumber", "E2E-SPA-" + runId, "supplierId", supplierA,
                "productId", productId, "orderedQuantity", 250, "unitPrice", 24, "notes", "Deliver in 50 L drums"), 201));
        long poB = id(adminPost("/purchase-orders", Map.of("poNumber", "E2E-SPB-" + runId, "supplierId", supplierB,
                "productId", productId, "orderedQuantity", 100, "unitPrice", 25), 201));

        // Admin provisions a login for supplier A.
        String email = "alpha-login-" + runId + "@supplier.test";
        JsonNode login = data(adminPost("/admin/users", Map.of("email", email, "password", "Supplier@1234",
                "fullName", "Alpha Orders Desk", "role", "ROLE_SUPPLIER", "supplierId", supplierA), 201));
        assertThat(login.get("supplierId").asLong()).isEqualTo(supplierA);
        assertThat(login.get("companyName").asText()).isEqualTo("Alpha Acids");

        // A supplier role always needs a supplier, and only suppliers may have one.
        perform(post(API + "/admin/users"), adminToken, Map.of("email", "x-" + runId + "@s.test", "password", "Supplier@1234",
                "fullName", "X", "role", "ROLE_SUPPLIER")).andExpect(status().isBadRequest());
        perform(post(API + "/admin/users"), adminToken, Map.of("email", "y-" + runId + "@s.test", "password", "Operator@1234",
                "fullName", "Y", "role", "ROLE_MANUFACTURER", "supplierId", supplierA)).andExpect(status().isBadRequest());

        JsonNode auth = data(perform(post(API + "/auth/login"), null, Map.of("email", email, "password", "Supplier@1234"))
                .andExpect(status().isOk()));
        assertThat(auth.get("role").asText()).isEqualTo("ROLE_SUPPLIER");
        String supplierToken = auth.get("accessToken").asText();

        JsonNode profile = data(perform(get(API + "/supplier-portal/profile"), supplierToken, null).andExpect(status().isOk()));
        assertThat(profile.get("supplierCode").asText()).isEqualTo("E2E-SA-" + runId);

        JsonNode orders = data(perform(get(API + "/supplier-portal/purchase-orders"), supplierToken, null)
                .andExpect(status().isOk()));
        assertThat(orders).hasSize(1);
        JsonNode order = orders.get(0);
        assertThat(order.get("id").asLong()).isEqualTo(poA);
        assertThat(order.get("productName").asText()).isEqualTo("Nitric Acid E2E");
        assertThat(order.get("notes").asText()).isEqualTo("Deliver in 50 L drums");
        assertThat(order.get("status").asText()).isEqualTo("APPROVED");
        assertMoney(order, "totalAmount", "6000");
        assertThat(order.get("expectedDeliveryDate").isNull()).isFalse();

        data(perform(get(API + "/supplier-portal/purchase-orders/" + poA), supplierToken, null).andExpect(status().isOk()));
        // Another supplier's order is reported as not found, not forbidden.
        perform(get(API + "/supplier-portal/purchase-orders/" + poB), supplierToken, null).andExpect(status().isNotFound());

        // Receiving is reflected for the supplier.
        adminPost("/inventory/receive", Map.of("purchaseOrderId", poA), 201);
        JsonNode received = data(perform(get(API + "/supplier-portal/purchase-orders/" + poA), supplierToken, null)
                .andExpect(status().isOk()));
        assertThat(received.get("status").asText()).isEqualTo("RECEIVED");

        // Suppliers cannot use factory or customer endpoints.
        perform(get(API + "/purchase-orders"), supplierToken, null).andExpect(status().isForbidden());
        perform(get(API + "/customer-portal/catalog"), supplierToken, null).andExpect(status().isOk()); // public catalog
    }

    @Test
    @DisplayName("Health probes are public and report UP without exposing details")
    void healthProbes_arePublic() throws Exception {
        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            JsonNode health = json(mockMvc.perform(get(path)).andExpect(status().isOk()));
            assertThat(health.get("status").asText()).as(path).isEqualTo("UP");
            assertThat(health.has("components")).as(path + " hides details").isFalse();
        }
    }

    // ------------------------------------------------------------------ helpers

    private String loginAs(String email, String password) throws Exception {
        JsonNode body = data(perform(post(API + "/auth/login"), null, Map.of("email", email, "password", password))
                .andExpect(status().isOk()));
        return body.get("accessToken").asText();
    }

    private ResultActions perform(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                                  String token, Object body) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(req);
    }

    private ResultActions adminPost(String path, Object body, int expectedStatus) throws Exception {
        return perform(post(API + path), adminToken, body).andExpect(status().is(expectedStatus));
    }

    private ResultActions adminPostRaw(String path, Object body) throws Exception {
        return perform(post(API + path), adminToken, body);
    }

    private ResultActions adminGet(String path, int expectedStatus) throws Exception {
        return perform(get(API + path), adminToken, null).andExpect(status().is(expectedStatus));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private JsonNode data(ResultActions result) throws Exception {
        JsonNode root = json(result);
        assertThat(root.get("success").asBoolean()).isTrue();
        return root.get("data");
    }

    /** Error responses: not successful, and the client gets a 4xx (business rule) or error body. */
    private JsonNode error(ResultActions result) throws Exception {
        int status = result.andReturn().getResponse().getStatus();
        assertThat(status).as("error status").isGreaterThanOrEqualTo(400);
        JsonNode root = json(result);
        assertThat(root.get("success").asBoolean()).isFalse();
        return root;
    }

    private long id(ResultActions result) throws Exception {
        return data(result).get("id").asLong();
    }

    private static void assertMoney(JsonNode node, String field, String expected) {
        assertThat(node.get(field)).as(field).isNotNull();
        assertThat(node.get(field).decimalValue()).as(field).isEqualByComparingTo(new BigDecimal(expected));
    }
}
