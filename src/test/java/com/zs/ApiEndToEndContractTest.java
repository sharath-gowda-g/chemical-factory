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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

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
        addToCatalog(supplierId, productId, "8", "100000");

        // Older lot: 100 L @ ₹8, received and released by QC.
        long po1 = id(adminPost("/purchase-orders", Map.of(
                "poNumber", "E2E-PO1-" + runId, "supplierId", supplierId, "productId", productId,
                "orderedQuantity", 100, "unitPrice", 8), 201));
        accept(po1);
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
        accept(po2);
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
        addToCatalog(supplierA, productId, "24", "1000");
        addToCatalog(supplierB, productId, "25", "1000");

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
        assertThat(order.get("status").asText()).isEqualTo("SENT");
        assertMoney(order, "totalAmount", "6000");
        assertThat(order.get("expectedDeliveryDate").isNull()).isFalse();

        data(perform(get(API + "/supplier-portal/purchase-orders/" + poA), supplierToken, null).andExpect(status().isOk()));
        // Another supplier's order is reported as not found, not forbidden.
        perform(get(API + "/supplier-portal/purchase-orders/" + poB), supplierToken, null).andExpect(status().isNotFound());

        // Goods cannot be received before the supplier accepts.
        error(adminPostRaw("/inventory/receive", Map.of("purchaseOrderId", poA)).andExpect(status().isConflict()));

        // The supplier answers its own order only: accept with a delivery date, then ship.
        String deliveryDate = LocalDate.now().plusDays(4).toString();
        perform(post(API + "/supplier-portal/purchase-orders/" + poB + "/accept"), supplierToken,
                Map.of("deliveryDate", deliveryDate)).andExpect(status().isNotFound());
        perform(post(API + "/supplier-portal/purchase-orders/" + poA + "/accept"), supplierToken,
                Map.of("deliveryDate", LocalDate.now().minusDays(1).toString())).andExpect(status().isBadRequest());
        JsonNode accepted = data(perform(post(API + "/supplier-portal/purchase-orders/" + poA + "/accept"), supplierToken,
                Map.of("deliveryDate", deliveryDate, "note", "50 L HDPE drums")).andExpect(status().isOk()));
        assertThat(accepted.get("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.get("expectedDeliveryDate").asText()).isEqualTo(deliveryDate);
        assertThat(accepted.get("supplierNote").asText()).isEqualTo("50 L HDPE drums");
        error(perform(post(API + "/supplier-portal/purchase-orders/" + poA + "/reject"), supplierToken,
                Map.of("reason", "changed our mind")).andExpect(status().isConflict()));
        JsonNode shipped = data(perform(post(API + "/supplier-portal/purchase-orders/" + poA + "/ship"), supplierToken,
                Map.of("reference", "KA-01-AB-1234")).andExpect(status().isOk()));
        assertThat(shipped.get("status").asText()).isEqualTo("SHIPPED");
        assertThat(shipped.get("shipmentReference").asText()).isEqualTo("KA-01-AB-1234");
        error(perform(post(API + "/purchase-orders/" + poA + "/cancel"), adminToken, Map.of("reason", "late"))
                .andExpect(status().isConflict()));

        // Partial deliveries: 100 of 250 L now, the rest later; each delivery is its own lot.
        JsonNode part1 = data(adminPost("/inventory/receive", Map.of("purchaseOrderId", poA, "quantity", 100), 201));
        assertMoney(part1, "quantity", "100");
        error(adminPostRaw("/inventory/receive", Map.of("purchaseOrderId", poA, "quantity", 151)).andExpect(status().isConflict()));
        JsonNode partly = data(perform(get(API + "/supplier-portal/purchase-orders/" + poA), supplierToken, null)
                .andExpect(status().isOk()));
        assertThat(partly.get("status").asText()).isEqualTo("PARTIALLY_RECEIVED");
        assertMoney(partly.get("lines").get(0), "outstandingQuantity", "150");
        JsonNode part2 = data(adminPost("/inventory/receive", Map.of("purchaseOrderId", poA), 201));
        assertMoney(part2, "quantity", "150");
        assertThat(part2.get("lotNumber").asText()).isEqualTo(part1.get("lotNumber").asText() + "-2");

        // Receiving is reflected for the supplier.
        JsonNode received = data(perform(get(API + "/supplier-portal/purchase-orders/" + poA), supplierToken, null)
                .andExpect(status().isOk()));
        assertThat(received.get("status").asText()).isEqualTo("RECEIVED");

        // Suppliers cannot use factory or customer endpoints.
        perform(get(API + "/purchase-orders"), supplierToken, null).andExpect(status().isForbidden());
        perform(get(API + "/customer-portal/catalog"), supplierToken, null).andExpect(status().isOk()); // public catalog
    }

    @Test
    @DisplayName("Auto-sourcing: shortage goes to the cheapest supplier up to its maximum, the rest to the next cheapest")
    void autoSourcing_cheapestFirst_thenNext_nearestOnTie() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-AS-" + runId, "name", "Auto Sourced Acid",
                "rawMaterialCost", 8, "productionCost", 4), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-ASC-" + runId, "name", "AS Buyer"), 201));
        long a = supplier("A", "50");
        long b = supplier("B", "10");
        long c = supplier("C", "5");
        long d = supplier("D", "80");
        addToCatalog(a, productId, "8", "900");
        addToCatalog(b, productId, "9", "500");   // same price as D but nearer, so B goes before D
        addToCatalog(c, productId, "10", "2000");
        addToCatalog(d, productId, "9", "500");

        // Preview: nothing placed.
        JsonNode preview = data(adminGet("/procurement/sourcing-plan?productId=" + productId + "&quantity=1000", 200));
        assertThat(preview.get("lines")).hasSize(2);
        assertMoney(preview, "totalAmount", "8100");
        assertThat(data(adminGet("/purchase-orders", 200)).findValuesAsText("productCode")).doesNotContain("E2E-AS-" + runId);

        // Customer order of 1000 with no stock: 900 from A @ 8, then 100 from B @ 9.
        JsonNode so = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 1000, "unitPrice", 20), 201));
        long soId = so.get("id").asLong();
        assertThat(so.get("autoPurchaseOrderNumbers")).hasSize(2);
        assertThat(so.get("procurementMessage").asText())
                .contains("Shortage of 1000").contains("E2E-A-" + runId).contains("E2E-B-" + runId).doesNotContain("NOT COVERED");

        JsonNode po1 = po("PO-AUTO-" + soId + "-1");
        assertThat(po1.get("supplierCode").asText()).isEqualTo("E2E-A-" + runId);
        assertMoney(po1, "orderedQuantity", "900");
        assertMoney(po1, "unitPrice", "8");
        JsonNode po2 = po("PO-AUTO-" + soId + "-2");
        assertThat(po2.get("supplierCode").asText()).isEqualTo("E2E-B-" + runId);
        assertMoney(po2, "orderedQuantity", "100");
        assertMoney(po2, "unitPrice", "9");

        // The outcome is kept on the order's material requirement for later reference.
        assertThat(data(adminGet("/material-requirements/" + soId, 200)).get(0).get("notes").asText())
                .contains("PO-AUTO-" + soId + "-1");

        // A second order only sources its own extra demand: the 1000 already on order is not ordered again.
        JsonNode so2 = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 200, "unitPrice", 20), 201));
        assertThat(so2.get("autoPurchaseOrderNumbers")).hasSize(1);
        JsonNode po3 = po("PO-AUTO-" + so2.get("id").asLong() + "-1");
        assertThat(po3.get("supplierCode").asText()).isEqualTo("E2E-A-" + runId);
        assertMoney(po3, "orderedQuantity", "200");

        // Customers never see supplier details, but their orders are sourced the same way.
        JsonNode portalOrder = data(perform(post(API + "/customer-portal/orders"), customerToken, Map.of(
                "companyName", "Portal Buyer", "gstNumber", "29AS" + runId, "email", "as-" + runId + "@buyer.test",
                "productId", productId, "quantity", 50)).andExpect(status().isCreated()));
        assertThat(portalOrder.has("procurementMessage")).isFalse();
        assertThat(portalOrder.has("autoPurchaseOrderNumbers")).isFalse();
        assertThat(portalOrder.has("totalCost")).as("customers never see factory cost").isFalse();
        assertThat(portalOrder.has("grossProfit")).isFalse();
        assertMoney(po("PO-AUTO-" + portalOrder.get("id").asLong() + "-1"), "orderedQuantity", "50");
    }

    @Test
    @DisplayName("Auto-sourcing: when suppliers cannot cover the shortage, the uncovered quantity is reported")
    void autoSourcing_insufficientCapacity_andNoSupplier() throws Exception {
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-ASX-" + runId, "name", "AS Buyer 2"), 201));

        long limited = id(adminPost("/products", Map.of("code", "E2E-LIM-" + runId, "name", "Limited Supply"), 201));
        long x = supplier("X", null);
        addToCatalog(x, limited, "5", "300");
        JsonNode so = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", limited,
                "orderedQuantity", 500, "unitPrice", 10), 201));
        assertThat(so.get("autoPurchaseOrderNumbers")).hasSize(1);
        assertThat(so.get("procurementMessage").asText()).contains("SHORTAGE NOT COVERED: 200");
        assertMoney(po("PO-AUTO-" + so.get("id").asLong() + "-1"), "orderedQuantity", "300");

        long unsourced = id(adminPost("/products", Map.of("code", "E2E-NONE-" + runId, "name", "No Supplier"), 201));
        JsonNode so2 = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", unsourced,
                "orderedQuantity", 50, "unitPrice", 10), 201));
        assertThat(so2.get("autoPurchaseOrderNumbers")).isEmpty();
        assertThat(so2.get("procurementMessage").asText()).contains("No supplier").contains("SHORTAGE NOT COVERED: 50");
    }

    @Test
    @DisplayName("Manual purchase orders must respect the supplier catalog and its maximum supply")
    void manualPurchaseOrder_respectsSupplierCatalog() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-MAN-" + runId, "name", "Manual"), 201));
        long other = id(adminPost("/products", Map.of("code", "E2E-OTH-" + runId, "name", "Other"), 201));
        long s = supplier("M", "12");
        addToCatalog(s, productId, "7", "400");

        JsonNode notOffered = error(perform(post(API + "/purchase-orders"), adminToken, Map.of("supplierId", s,
                "productId", other, "orderedQuantity", 10, "unitPrice", 7)).andExpect(status().isBadRequest()));
        assertThat(notOffered.get("message").asText()).contains("does not supply");

        JsonNode tooMuch = error(perform(post(API + "/purchase-orders"), adminToken, Map.of("supplierId", s,
                "productId", productId, "orderedQuantity", 401, "unitPrice", 7)).andExpect(status().isBadRequest()));
        assertThat(tooMuch.get("message").asText()).contains("at most 400");

        adminPost("/purchase-orders", Map.of("supplierId", s, "productId", productId, "orderedQuantity", 400, "unitPrice", 7), 201);

        JsonNode catalog = data(adminGet("/suppliers/" + s + "/products", 200));
        assertThat(catalog).hasSize(1);
        assertMoney(catalog.get(0), "maxSupplyQuantity", "400");
        assertMoney(data(adminGet("/suppliers/" + s, 200)), "distanceKm", "12");
    }

    @Test
    @DisplayName("Edit and deactivate products, customers and suppliers; inactive records block new orders")
    void editAndDeactivate() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-ED-" + runId, "name", "Editable", "rawMaterialCost", 5), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-EDC-" + runId, "name", "Edit Buyer"), 201));
        long supplierId = supplier("ED", "30");
        addToCatalog(supplierId, productId, "5", "1000");

        JsonNode product = data(perform(put(API + "/products/" + productId), adminToken, Map.of("name", "Edited Name",
                "rawMaterialCost", 6, "productionCost", 2, "standardCost", 8, "benchmarkSellingPrice", 12, "active", true))
                .andExpect(status().isOk()));
        assertThat(product.get("name").asText()).isEqualTo("Edited Name");
        assertThat(product.get("code").asText()).isEqualTo("E2E-ED-" + runId);
        assertMoney(product, "benchmarkSellingPrice", "12");

        JsonNode supplier = data(perform(put(API + "/suppliers/" + supplierId), adminToken, Map.of("name", "Supplier ED v2",
                "distanceKm", 25, "active", true)).andExpect(status().isOk()));
        assertMoney(supplier, "distanceKm", "25");

        // Inactive customer / product / supplier
        perform(put(API + "/customers/" + customerId), adminToken, Map.of("name", "Edit Buyer", "active", false))
                .andExpect(status().isOk());
        error(perform(post(API + "/sales-orders"), adminToken, Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 10, "unitPrice", 12)).andExpect(status().isBadRequest()));
        perform(put(API + "/customers/" + customerId), adminToken, Map.of("name", "Edit Buyer", "active", true))
                .andExpect(status().isOk());

        perform(put(API + "/suppliers/" + supplierId), adminToken, Map.of("name", "Supplier ED v2", "active", false))
                .andExpect(status().isOk());
        JsonNode inactiveSupplier = error(perform(post(API + "/purchase-orders"), adminToken, Map.of("supplierId", supplierId,
                "productId", productId, "orderedQuantity", 10, "unitPrice", 5)).andExpect(status().isBadRequest()));
        assertThat(inactiveSupplier.get("message").asText()).contains("inactive");
        JsonNode noSourcing = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 10, "unitPrice", 12), 201));
        assertThat(noSourcing.get("autoPurchaseOrderNumbers")).isEmpty();

        perform(put(API + "/products/" + productId), adminToken, Map.of("name", "Edited Name", "rawMaterialCost", 6,
                "productionCost", 2, "standardCost", 8, "benchmarkSellingPrice", 12, "active", false)).andExpect(status().isOk());
        error(perform(post(API + "/sales-orders"), adminToken, Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 10, "unitPrice", 12)).andExpect(status().isBadRequest()));
        for (JsonNode p : data(mockMvc.perform(get(API + "/customer-portal/catalog")).andExpect(status().isOk()))) {
            assertThat(p.get("id").asLong()).isNotEqualTo(productId);
        }

        JsonNode audit = data(adminGet("/admin/audit-log?entityType=Product&size=200", 200));
        assertThat(audit.get("content").findValuesAsText("details")).anyMatch(d -> d.contains("E2E-ED-" + runId) && d.contains("INACTIVE"));
    }

    @Test
    @DisplayName("Cancel sales and purchase orders with a reason; only open orders can be cancelled")
    void cancelOrders() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-CX-" + runId, "name", "Cancellable", "rawMaterialCost", 5), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-CXC-" + runId, "name", "Cancel Buyer"), 201));
        long supplierId = supplier("CX", "10");
        addToCatalog(supplierId, productId, "5", "1000");

        JsonNode so = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 100, "unitPrice", 9), 201));
        long soId = so.get("id").asLong();
        long autoPoId = po("PO-AUTO-" + soId + "-1").get("id").asLong();

        perform(post(API + "/sales-orders/" + soId + "/cancel"), adminToken, Map.of("reason", " "))
                .andExpect(status().isBadRequest());
        JsonNode cancelled = data(perform(post(API + "/sales-orders/" + soId + "/cancel"), adminToken,
                Map.of("reason", "Customer withdrew the order")).andExpect(status().isOk()));
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancellationReason").asText()).isEqualTo("Customer withdrew the order");
        error(perform(post(API + "/sales-orders/" + soId + "/cancel"), adminToken, Map.of("reason", "again"))
                .andExpect(status().isConflict()));
        error(perform(post(API + "/sales-orders/" + soId + "/deliver"), adminToken, null).andExpect(status().isConflict()));
        JsonNode req = data(adminGet("/material-requirements/" + soId, 200)).get(0);
        assertMoney(req, "shortageQuantity", "0");
        assertThat(req.get("notes").asText()).isEqualTo("Order cancelled: Customer withdrew the order");
        for (JsonNode open : data(adminGet("/material-requirements", 200))) {
            assertThat(open.get("salesOrderId").asLong()).isNotEqualTo(soId);
        }

        JsonNode po = data(perform(post(API + "/purchase-orders/" + autoPoId + "/cancel"), adminToken,
                Map.of("reason", "No longer needed")).andExpect(status().isOk()));
        assertThat(po.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(po.get("cancellationReason").asText()).isEqualTo("No longer needed");

        long receivedPo = id(adminPost("/purchase-orders", Map.of("supplierId", supplierId, "productId", productId,
                "orderedQuantity", 50, "unitPrice", 5), 201));
        accept(receivedPo);
        adminPost("/inventory/receive", Map.of("purchaseOrderId", receivedPo), 201);
        error(perform(post(API + "/purchase-orders/" + receivedPo + "/cancel"), adminToken, Map.of("reason", "late"))
                .andExpect(status().isConflict()));

        JsonNode audit = data(adminGet("/admin/audit-log?action=SALES_ORDER_CANCELLED&size=200", 200));
        JsonNode entry = null;
        for (JsonNode e : audit.get("content")) {
            if (e.get("entityId").asText().equals(String.valueOf(soId))) {
                entry = e;
            }
        }
        assertThat(entry).as("cancellation is audited").isNotNull();
        assertThat(entry.get("actorEmail").asText()).isEqualTo("admin@chemicalfactory.com");
        assertThat(entry.get("details").asText()).contains("Customer withdrew the order");
    }

    @Test
    @DisplayName("Multi-line orders: grouped auto POs, per-line receiving, dispatch, lot ledger, allocations, per-line costing")
    void multiLineOrders_endToEnd() throws Exception {
        long acid = id(adminPost("/products", Map.of("code", "E2E-ML-A-" + runId, "name", "Multi Acid",
                "rawMaterialCost", 8, "productionCost", 4, "benchmarkSellingPrice", 18), 201));
        long base = id(adminPost("/products", Map.of("code", "E2E-ML-B-" + runId, "name", "Multi Base", "unitOfMeasure", "KG",
                "rawMaterialCost", 15, "productionCost", 5, "benchmarkSellingPrice", 30), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-MLC-" + runId, "name", "Multi Buyer"), 201));
        long supplierId = supplier("ML", "20");
        addToCatalog(supplierId, acid, "8", "1000");
        addToCatalog(supplierId, base, "15", "1000");

        // One order, two chemicals; no stock yet.
        JsonNode so = data(adminPost("/sales-orders", Map.of("customerId", customerId, "lines", List.of(
                Map.of("productId", acid, "orderedQuantity", 100, "unitPrice", 18),
                Map.of("productId", base, "orderedQuantity", 50, "unitPrice", 30))), 201));
        long soId = so.get("id").asLong();
        assertThat(so.get("orderNumber").asText()).matches("SO-\\d{4}-\\d{6}");
        assertThat(so.get("lineCount").asInt()).isEqualTo(2);
        assertThat(so.get("productCode").isNull()).as("legacy fields only for single-line orders").isTrue();
        assertMoney(so, "totalAmount", "3300");
        assertMoney(so, "totalCost", "2200");   // 100 x (8+4) + 50 x (15+5)
        assertMoney(so, "grossProfit", "1100");

        // Auto-sourcing: both shortages go to the same supplier, so ONE purchase order with two lines.
        assertThat(so.get("autoPurchaseOrderNumbers")).hasSize(1);
        JsonNode po = po("PO-AUTO-" + soId + "-1");
        assertThat(po.get("lineCount").asInt()).isEqualTo(2);
        assertMoney(po, "totalAmount", "1550");   // 100 x 8 + 50 x 15
        long poId = po.get("id").asLong();
        assertThat(po.get("status").asText()).isEqualTo("SENT");
        assertThat(po.get("sourceSalesOrderId").asLong()).isEqualTo(soId);
        accept(poId);

        // Duplicate chemicals are rejected; a multi-line PO must be received line by line.
        perform(post(API + "/sales-orders"), adminToken, Map.of("customerId", customerId, "lines", List.of(
                Map.of("productId", acid, "orderedQuantity", 1, "unitPrice", 18),
                Map.of("productId", acid, "orderedQuantity", 2, "unitPrice", 18)))).andExpect(status().isBadRequest());
        error(perform(post(API + "/inventory/receive"), adminToken, Map.of("purchaseOrderId", poId)).andExpect(status().isBadRequest()));

        long[] lotIds = new long[2];
        for (int i = 0; i < 2; i++) {
            long lineId = po.get("lines").get(i).get("id").asLong();
            JsonNode lot = data(adminPost("/inventory/receive", Map.of("purchaseOrderId", poId, "purchaseOrderLineId", lineId), 201));
            assertThat(lot.get("purchaseOrderLineId").asLong()).isEqualTo(lineId);
            lotIds[i] = lot.get("id").asLong();
            error(perform(post(API + "/inventory/receive"), adminToken, Map.of("purchaseOrderId", poId, "purchaseOrderLineId", lineId))
                    .andExpect(status().isConflict()));
        }
        assertThat(po("PO-AUTO-" + soId + "-1").get("status").asText()).isEqualTo("RECEIVED");

        // QC releases only the acid lot: dispatch must refuse the whole order.
        adminPost("/qc-inspections", Map.of("materialLotId", lotIds[0], "status", "PASSED"), 201);
        JsonNode blocked = error(adminPostRaw("/sales-orders/" + soId + "/deliver", null).andExpect(status().isConflict()));
        assertThat(blocked.get("message").asText()).contains("E2E-ML-B-" + runId);
        assertMoney(data(adminGet("/inventory/lots/" + lotIds[0], 200)), "quantity", "100");

        adminPost("/qc-inspections", Map.of("materialLotId", lotIds[1], "status", "PASSED"), 201);
        JsonNode delivered = data(adminPost("/sales-orders/" + soId + "/deliver", null, 200));
        assertThat(delivered.get("status").asText()).isEqualTo("DELIVERED");
        assertMoney(delivered, "totalCost", "2200");
        assertMoney(delivered.get("lines").get(1), "lineCost", "1000");

        // Lot ledger and allocations.
        JsonNode movements = data(adminGet("/inventory/lots/" + lotIds[0] + "/movements", 200));
        assertThat(movements.findValuesAsText("movementType")).containsExactly("RECEIVED", "RELEASED", "CONSUMED");
        assertMoney(movements.get(2), "quantity", "-100");
        assertMoney(movements.get(2), "balanceAfter", "0");
        JsonNode allocations = data(adminGet("/inventory/lots/" + lotIds[1] + "/allocations", 200));
        assertThat(allocations).hasSize(1);
        assertThat(allocations.get(0).get("salesOrderNumber").asText()).isEqualTo(so.get("orderNumber").asText());
        assertMoney(allocations.get(0), "quantity", "50");
        assertMoney(allocations.get(0), "unitCost", "15");

        // Per-line costing from exact allocations.
        JsonNode costing = data(adminGet("/costing/sales-orders/" + soId, 200));
        assertThat(costing.get("lines")).hasSize(2);
        assertMoney(costing, "totalCogs", "2200");
        assertThat(costing.get("lines").get(0).get("tiers").get(0).get("tierName").asText()).startsWith("Fulfilled Lot (LOT-E2E-ML-A-");

        // Requirements: one per line, closed after delivery.
        JsonNode reqs = data(adminGet("/material-requirements/" + soId, 200));
        assertThat(reqs).hasSize(2);
        assertThat(reqs.findValuesAsText("status")).containsOnly("STOCK_ALLOCATED");
    }

    @Test
    @DisplayName("Customer portal: my orders list without factory costs; a linked account cannot use another GSTIN")
    void customerPortal_myOrders_andGstinGuard() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-MY-" + runId, "name", "My Order Acid",
                "benchmarkSellingPrice", 20), 201));
        String gst = "29MY" + runId;
        Map<String, Object> order = Map.of("companyName", "My Orders Ltd", "gstNumber", gst,
                "email", "my-" + runId + "@buyer.test", "productId", productId, "quantity", 5);

        JsonNode placed = data(perform(post(API + "/customer-portal/orders"), customerToken, order).andExpect(status().isCreated()));
        assertThat(placed.get("orderNumber").asText()).matches("SO-\\d{4}-\\d{6}");

        JsonNode mine = data(perform(get(API + "/customer-portal/orders"), customerToken, null).andExpect(status().isOk()));
        assertThat(mine.findValuesAsText("orderNumber")).contains(placed.get("orderNumber").asText());
        assertThat(mine.get(0).has("totalCost")).isFalse();
        assertThat(mine.get(0).get("lines").get(0).get("productCode").asText()).isEqualTo("E2E-MY-" + runId);

        Map<String, Object> otherCompany = Map.of("companyName", "Someone Else", "gstNumber", "29OTHER" + runId,
                "email", "x-" + runId + "@other.test", "productId", productId, "quantity", 5);
        JsonNode refused = error(perform(post(API + "/customer-portal/orders"), customerToken, otherCompany)
                .andExpect(status().isBadRequest()));
        assertThat(refused.get("message").asText()).contains("does not match your company account");
    }

    @Test
    @DisplayName("Shelf life: expired goods refused, expired lots never released or dispatched, FEFO dispatch order")
    void shelfLifeControl() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-EXP-" + runId, "name", "Perishable Peroxide",
                "rawMaterialCost", 18, "productionCost", 7), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-EXC-" + runId, "name", "Expiry Buyer"), 201));
        long supplierId = supplier("EXP", "10");
        addToCatalog(supplierId, productId, "18", "10000");
        LocalDate today = LocalDate.now();

        // Expired goods cannot be received.
        long po0 = id(adminPost("/purchase-orders", Map.of("supplierId", supplierId, "productId", productId,
                "orderedQuantity", 10, "unitPrice", 18), 201));
        error(perform(post(API + "/inventory/receive"), adminToken, Map.of("purchaseOrderId", po0,
                "expiryDate", today.minusDays(1).toString())).andExpect(status().isBadRequest()));

        // FEFO: an older lot with a LATER expiry, then a newer lot with an EARLIER expiry.
        long lateLot = receiveAndRelease(supplierId, productId, 100, today.plusDays(200));
        long soonLot = receiveAndRelease(supplierId, productId, 50, today.plusDays(20));

        JsonNode expiring = data(adminGet("/inventory/lots/expiring?days=30", 200));
        assertThat(expiring.findValuesAsText("id")).contains(String.valueOf(soonLot)).doesNotContain(String.valueOf(lateLot));

        long so = id(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 50, "unitPrice", 35), 201));
        adminPost("/sales-orders/" + so + "/deliver", null, 200);
        JsonNode soonLotNow = data(adminGet("/inventory/lots/" + soonLot, 200));
        assertThat(soonLotNow.get("status").asText()).as("earliest expiry dispatched first").isEqualTo("CONSUMED");
        assertMoney(data(adminGet("/inventory/lots/" + lateLot, 200)), "quantity", "100");

        // The remaining released lot passes its expiry date: it disappears from available stock and
        // dispatch refuses to use it, even before the expiry run marks it.
        setExpiry(lateLot, today.minusDays(1));
        assertMoney(data(adminGet("/products/" + productId, 200)), "availableStock", "0");
        long so2 = id(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 10, "unitPrice", 35), 201));
        error(adminPostRaw("/sales-orders/" + so2 + "/deliver", null).andExpect(status().isConflict()));

        // The expiry run marks it EXPIRED and records it in the stock ledger.
        JsonNode run = data(adminPost("/inventory/lots/expire", null, 200));
        assertThat(run.get("lotNumbers").toString()).contains("E2E-EXP-" + runId);
        assertThat(data(adminGet("/inventory/lots/" + lateLot, 200)).get("status").asText()).isEqualTo("EXPIRED");
        JsonNode movements = data(adminGet("/inventory/lots/" + lateLot + "/movements", 200));
        assertThat(movements.get(movements.size() - 1).get("movementType").asText()).isEqualTo("EXPIRED");

        // An expired quarantine lot cannot be released by QC.
        long po3 = id(adminPost("/purchase-orders", Map.of("supplierId", supplierId, "productId", productId,
                "orderedQuantity", 5, "unitPrice", 18), 201));
        accept(po3);
        long quarantined = id(adminPost("/inventory/receive", Map.of("purchaseOrderId", po3,
                "expiryDate", today.plusDays(5).toString()), 201));
        setExpiry(quarantined, today.minusDays(1));
        JsonNode refused = error(perform(post(API + "/qc-inspections"), adminToken, Map.of("materialLotId", quarantined,
                "status", "PASSED")).andExpect(status().isConflict()));
        assertThat(refused.get("message").asText()).contains("expired");
    }

    private long receiveAndRelease(long supplierId, long productId, int quantity, LocalDate expiry) throws Exception {
        long po = id(adminPost("/purchase-orders", Map.of("supplierId", supplierId, "productId", productId,
                "orderedQuantity", quantity, "unitPrice", 18), 201));
        accept(po);
        long lot = id(adminPost("/inventory/receive", Map.of("purchaseOrderId", po, "expiryDate", expiry.toString()), 201));
        adminPost("/qc-inspections", Map.of("materialLotId", lot, "status", "PASSED"), 201);
        return lot;
    }

    /** Simulates the passage of time for one lot (the test transaction is rolled back afterwards). */
    private void setExpiry(long lotId, LocalDate expiry) {
        entityManager.flush();
        entityManager.createNativeQuery("update material_lots set expiry_date = :d where id = :id")
                .setParameter("d", expiry).setParameter("id", lotId).executeUpdate();
        entityManager.clear();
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

    @Test
    @DisplayName("Supplier rejects an automatic PO: the shortage is re-ordered from the next supplier, never back to one that declined")
    void supplierRejection_resourcesFromNextSupplier() throws Exception {
        long productId = id(adminPost("/products", Map.of("code", "E2E-RJ-" + runId, "name", "Rejected Reagent",
                "rawMaterialCost", 10, "productionCost", 2), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-RJC-" + runId, "name", "Reject Buyer"), 201));
        long cheap = supplier("RJ-CHEAP", "50");
        long dear = supplier("RJ-DEAR", "10");
        addToCatalog(cheap, productId, "10", "1000");
        addToCatalog(dear, productId, "12", "1000");
        String cheapToken = supplierLogin("rj-cheap", cheap);
        String dearToken = supplierLogin("rj-dear", dear);

        long soId = id(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", productId,
                "orderedQuantity", 300, "unitPrice", 20), 201));
        JsonNode first = po("PO-AUTO-" + soId + "-1");
        assertThat(first.get("supplierId").asLong()).isEqualTo(cheap);
        assertThat(first.get("status").asText()).isEqualTo("SENT");

        // A reason is required.
        perform(post(API + "/supplier-portal/purchase-orders/" + first.get("id").asLong() + "/reject"), cheapToken,
                Map.of("reason", " ")).andExpect(status().isBadRequest());
        JsonNode rejected = data(perform(post(API + "/supplier-portal/purchase-orders/" + first.get("id").asLong() + "/reject"),
                cheapToken, Map.of("reason", "Plant maintenance this month")).andExpect(status().isOk()));
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("rejectionReason").asText()).isEqualTo("Plant maintenance this month");

        // Re-ordered from the next supplier, same quantity, linked to the same sales order.
        JsonNode second = po("PO-AUTO-" + soId + "-2");
        assertThat(second.get("supplierId").asLong()).isEqualTo(dear);
        assertThat(second.get("status").asText()).isEqualTo("SENT");
        assertThat(second.get("sourceSalesOrderId").asLong()).isEqualTo(soId);
        assertMoney(second.get("lines").get(0), "orderedQuantity", "300");
        assertThat(data(adminGet("/material-requirements/" + soId, 200)).get(0).get("notes").asText())
                .contains("PO-AUTO-" + soId + "-1 was rejected by E2E-RJ-CHEAP-" + runId)
                .contains("PO-AUTO-" + soId + "-2");

        // The second supplier declines too: nobody else is left (the first one is never asked again).
        perform(post(API + "/supplier-portal/purchase-orders/" + second.get("id").asLong() + "/reject"), dearToken,
                Map.of("reason", "Out of stock")).andExpect(status().isOk());
        perform(get(API + "/purchase-orders/po-number/PO-AUTO-" + soId + "-3"), adminToken, null).andExpect(status().isNotFound());
        assertThat(data(adminGet("/material-requirements/" + soId, 200)).get(0).get("notes").asText())
                .contains("No other supplier in the catalog supplies this chemical")
                .contains("SHORTAGE NOT COVERED: 300");

        JsonNode audit = data(adminGet("/admin/audit-log?action=PURCHASE_ORDER_RESOURCED&size=200", 200));
        assertThat(audit.get("content").findValuesAsText("entityId")).contains(String.valueOf(first.get("id").asLong()));
    }

    @Test
    @DisplayName("GST invoices: issued on delivery, CGST+SGST in Karnataka vs IGST elsewhere, payments, outstanding, customer portal")
    void gstInvoicesAndPayments() throws Exception {
        // Product with HSN code at 18%; bad HSN codes and non-GST rates are refused.
        perform(post(API + "/products"), adminToken, Map.of("code", "E2E-GSTX-" + runId, "name", "X", "hsnCode", "12ab"))
                .andExpect(status().isBadRequest());
        perform(post(API + "/products"), adminToken, Map.of("code", "E2E-GSTY-" + runId, "name", "Y", "gstRate", 17))
                .andExpect(status().isBadRequest());
        long productId = id(adminPost("/products", Map.of("code", "E2E-GST-" + runId, "name", "Sulphuric Acid E2E",
                "rawMaterialCost", 20, "productionCost", 5, "hsnCode", "28070010", "gstRate", 18), 201));
        long supplierId = supplier("GST", "5");
        addToCatalog(supplierId, productId, "20", "100000");

        // Karnataka customer (state from GSTIN) and a Maharashtra customer (explicit state code).
        long local = id(adminPost("/customers", Map.of("customerCode", "E2E-KA-" + runId, "name", "Bengaluru Pharma",
                "gstNumber", "29AABCB1234C1Z5", "address", "Whitefield, Bengaluru"), 201));
        long remote = id(adminPost("/customers", Map.of("customerCode", "E2E-MH-" + runId, "name", "Pune Paints",
                "stateCode", "27"), 201));
        perform(post(API + "/customers"), adminToken, Map.of("customerCode", "E2E-XX-" + runId, "name", "Bad",
                "stateCode", "99")).andExpect(status().isBadRequest());
        JsonNode localCustomer = data(adminGet("/customers/" + local, 200));
        assertThat(localCustomer.get("stateCode").asText()).isEqualTo("29");
        assertThat(localCustomer.get("stateName").asText()).isEqualTo("Karnataka");

        receiveAndRelease(supplierId, productId, 300, LocalDate.now().plusYears(1));
        long soLocal = id(adminPost("/sales-orders", Map.of("customerId", local, "productId", productId,
                "orderedQuantity", 100, "unitPrice", 33.33), 201));
        long soRemote = id(adminPost("/sales-orders", Map.of("customerId", remote, "productId", productId,
                "orderedQuantity", 100, "unitPrice", 50), 201));
        // Not delivered yet: no invoice, and none can be issued.
        perform(get(API + "/invoices/sales-order/" + soLocal), adminToken, null).andExpect(status().isNotFound());
        error(adminPostRaw("/invoices/sales-order/" + soLocal, null).andExpect(status().isConflict()));

        adminPost("/sales-orders/" + soLocal + "/deliver", null, 200);
        adminPost("/sales-orders/" + soRemote + "/deliver", null, 200);

        // Intra-state: 100 x 33.33 = 3333.00 taxable; CGST 9% = 299.97, SGST 299.97; 3932.94 -> 3933 (+0.06).
        JsonNode inv = data(adminGet("/invoices/sales-order/" + soLocal, 200));
        assertThat(inv.get("invoiceNumber").asText()).matches("INV/\\d{4}-\\d{2}/\\d{6}");
        assertThat(inv.get("supplyType").asText()).isEqualTo("INTRA_STATE");
        assertThat(inv.get("sellerGstin").asText()).isEqualTo("29AAACC1234F1Z5");
        assertThat(inv.get("placeOfSupplyName").asText()).isEqualTo("Karnataka");
        assertThat(inv.get("buyerGstin").asText()).isEqualTo("29AABCB1234C1Z5");
        assertMoney(inv, "taxableAmount", "3333.00");
        assertMoney(inv, "cgstAmount", "299.97");
        assertMoney(inv, "sgstAmount", "299.97");
        assertMoney(inv, "igstAmount", "0");
        assertMoney(inv, "roundOff", "0.06");
        assertMoney(inv, "grandTotal", "3933");
        assertThat(inv.get("amountInWords").asText()).isEqualTo("Rupees Three Thousand Nine Hundred Thirty Three Only");
        assertThat(inv.get("lines").get(0).get("hsnCode").asText()).isEqualTo("28070010");
        assertThat(inv.get("status").asText()).isEqualTo("ISSUED");
        assertThat(LocalDate.parse(inv.get("dueDate").asText())).isEqualTo(LocalDate.parse(inv.get("invoiceDate").asText()).plusDays(30));
        error(adminPostRaw("/invoices/sales-order/" + soLocal, null).andExpect(status().isConflict()));

        // Inter-state: IGST 18% of 5000 = 900.
        JsonNode inter = data(adminGet("/invoices/sales-order/" + soRemote, 200));
        assertThat(inter.get("supplyType").asText()).isEqualTo("INTER_STATE");
        assertMoney(inter, "igstAmount", "900.00");
        assertMoney(inter, "cgstAmount", "0");
        assertMoney(inter, "grandTotal", "5900");

        // Payments: part, too much, rest.
        long invId = inv.get("id").asLong();
        JsonNode part = data(adminPost("/invoices/" + invId + "/payments", Map.of("amount", 1000, "method", "UPI",
                "reference", "UPI-123"), 201));
        assertThat(part.get("status").asText()).isEqualTo("PARTIALLY_PAID");
        assertMoney(part, "outstandingAmount", "2933");
        error(adminPostRaw("/invoices/" + invId + "/payments", Map.of("amount", 3000, "method", "UPI"))
                .andExpect(status().isConflict()));
        perform(post(API + "/invoices/" + invId + "/payments"), adminToken, Map.of("amount", 10, "method", "BITCOIN"))
                .andExpect(status().isBadRequest());

        // Outstanding report includes both customers before the rest is paid.
        JsonNode report = data(adminGet("/invoices/outstanding", 200));
        assertThat(report.get("customers").findValuesAsText("customerCode")).contains("E2E-KA-" + runId, "E2E-MH-" + runId);

        JsonNode paid = data(adminPost("/invoices/" + invId + "/payments", Map.of("amount", 2933, "method", "BANK_TRANSFER"), 201));
        assertThat(paid.get("status").asText()).isEqualTo("PAID");
        assertThat(paid.get("payments")).hasSize(2);
        assertThat(paid.get("payments").get(0).get("recordedBy").asText()).isEqualTo("admin@chemicalfactory.com");
        error(perform(post(API + "/invoices/" + invId + "/cancel"), adminToken, Map.of("reason", "x")).andExpect(status().isConflict()));
        assertThat(data(adminGet("/invoices/outstanding", 200)).get("customers").findValuesAsText("customerCode"))
                .doesNotContain("E2E-KA-" + runId);

        // The unpaid inter-state invoice can be cancelled.
        JsonNode cancelled = data(perform(post(API + "/invoices/" + inter.get("id").asLong() + "/cancel"), adminToken,
                Map.of("reason", "Wrong price")).andExpect(status().isOk()));
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertMoney(cancelled, "outstandingAmount", "0");

        // Customer portal: a customer sees only its own invoices.
        String email = "gst-" + runId + "@customer.test";
        adminPost("/admin/users", Map.of("email", email, "password", "Customer@1234", "fullName", "Buyer",
                "role", "ROLE_CUSTOMER"), 201);
        String customerToken = loginAs(email, "Customer@1234");
        assertThat(data(perform(get(API + "/customer-portal/invoices"), customerToken, null).andExpect(status().isOk()))).isEmpty();
        perform(get(API + "/customer-portal/invoices/" + invId), customerToken, null).andExpect(status().isNotFound());
        perform(get(API + "/invoices"), customerToken, null).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Production: recipe, order for a made product plans a batch and buys its raw materials, issue, output lot, QC, dispatch")
    void recipesAndProduction() throws Exception {
        long acid = id(adminPost("/products", Map.of("code", "E2E-RM-ACID-" + runId, "name", "Citric Acid E2E",
                "productType", "RAW_MATERIAL", "rawMaterialCost", 10), 201));
        long water = id(adminPost("/products", Map.of("code", "E2E-RM-H2O-" + runId, "name", "DM Water E2E",
                "productType", "RAW_MATERIAL", "rawMaterialCost", 1), 201));
        long cleaner = id(adminPost("/products", Map.of("code", "E2E-FG-CLN-" + runId, "name", "Descaler E2E",
                "productType", "FINISHED", "productionCost", 2, "benchmarkSellingPrice", 20, "hsnCode", "34029099"), 201));
        long customerId = id(adminPost("/customers", Map.of("customerCode", "E2E-PRC-" + runId, "name", "Descaler Buyer",
                "stateCode", "29"), 201));
        long supplierId = supplier("PRD", "5");
        addToCatalog(supplierId, acid, "10", "100000");
        addToCatalog(supplierId, water, "1", "100000");

        // Rules: raw materials are not sold; finished goods are not bought; a recipe cannot use a finished good.
        perform(post(API + "/sales-orders"), adminToken, Map.of("customerId", customerId, "productId", acid,
                "orderedQuantity", 1, "unitPrice", 10)).andExpect(status().isBadRequest());
        perform(put(API + "/suppliers/" + supplierId + "/products/" + cleaner), adminToken,
                Map.of("unitPrice", 5, "maxSupplyQuantity", 10)).andExpect(status().isBadRequest());
        error(perform(put(API + "/recipes/" + acid), adminToken, Map.of("outputQuantity", 1,
                "ingredients", List.of(Map.of("productId", water, "quantity", 1)))).andExpect(status().isConflict()));
        error(perform(put(API + "/recipes/" + cleaner), adminToken, Map.of("outputQuantity", 1,
                "ingredients", List.of(Map.of("productId", cleaner, "quantity", 1)))).andExpect(status().isConflict()));

        // Recipe: 100 L descaler = 40 L acid (₹10) + 60 L water (₹1) -> ₹460 per run, ₹4.60 per litre.
        JsonNode recipe = data(perform(put(API + "/recipes/" + cleaner), adminToken, Map.of("outputQuantity", 100,
                "ingredients", List.of(Map.of("productId", acid, "quantity", 40), Map.of("productId", water, "quantity", 60))))
                .andExpect(status().isOk()));
        assertMoney(recipe, "materialCostPerRun", "460");
        assertMoney(recipe, "materialCostPerUnit", "4.6");
        assertThat(recipe.get("ingredients").get(0).get("costSource").asText()).isEqualTo("SUPPLIER");
        assertMoney(data(adminGet("/products/" + cleaner, 200)), "rawMaterialCost", "4.6");

        // A customer order for 200 L: a batch is planned and its raw materials are ordered from the supplier.
        JsonNode so = data(adminPost("/sales-orders", Map.of("customerId", customerId, "productId", cleaner,
                "orderedQuantity", 200, "unitPrice", 20), 201));
        long soId = so.get("id").asLong();
        assertThat(so.get("productionBatchNumbers")).hasSize(1);
        assertThat(so.get("procurementMessage").asText()).contains("Production batch PB-");
        JsonNode po = po("PO-AUTO-" + soId + "-1");
        assertThat(po.get("lineCount").asInt()).isEqualTo(2);   // 80 L acid + 120 L water
        assertMoney(po, "totalAmount", "920");
        JsonNode batch = data(adminGet("/production-batches", 200)).get(0);
        long batchId = batch.get("id").asLong();
        assertThat(batch.get("batchNumber").asText()).isEqualTo(so.get("productionBatchNumbers").get(0).asText());
        assertThat(batch.get("status").asText()).isEqualTo("PLANNED");
        assertThat(batch.get("sourceSalesOrderId").asLong()).isEqualTo(soId);
        assertThat(batch.get("materialsAvailable").asBoolean()).isFalse();

        // Cannot start before the raw materials are in stock and released.
        assertThat(error(adminPostRaw("/production-batches/" + batchId + "/start", null).andExpect(status().isConflict()))
                .get("message").asText()).contains("raw material short");

        accept(po.get("id").asLong());
        for (JsonNode line : po.get("lines")) {
            long lot = id(adminPost("/inventory/receive", Map.of("purchaseOrderId", po.get("id").asLong(),
                    "purchaseOrderLineId", line.get("id").asLong()), 201));
            adminPost("/qc-inspections", Map.of("materialLotId", lot, "status", "PASSED"), 201);
        }
        assertThat(data(adminGet("/production-batches/" + batchId, 200)).get("materialsAvailable").asBoolean()).isTrue();

        // Start: raw material lots are issued and recorded.
        JsonNode started = data(adminPost("/production-batches/" + batchId + "/start", null, 200));
        assertThat(started.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(started.get("issues")).hasSize(2);
        assertMoney(started, "materialCost", "920");
        assertMoney(data(adminGet("/products/" + acid, 200)), "availableStock", "0");
        perform(post(API + "/production-batches/" + batchId + "/cancel"), adminToken, Map.of("reason", "x"))
                .andExpect(status().isConflict());

        // Complete with 190 L: yield 95 %, waste 10 L, cost (920 + 190 x 2) / 190 = 6.8421 per litre.
        JsonNode done = data(adminPost("/production-batches/" + batchId + "/complete", Map.of("actualQuantity", 190,
                "expiryDate", LocalDate.now().plusYears(1).toString()), 200));
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertMoney(done, "yieldPercent", "95");
        assertMoney(done, "wasteQuantity", "10");
        assertMoney(done, "conversionCost", "380");
        assertMoney(done, "unitCost", "6.8421");
        long outputLot = done.get("outputLotId").asLong();
        JsonNode lot = data(adminGet("/inventory/lots/" + outputLot, 200));
        assertThat(lot.get("status").asText()).isEqualTo("QUARANTINE");
        assertThat(lot.get("productionBatchId").asLong()).isEqualTo(batchId);
        assertMoney(lot, "quantity", "190");
        JsonNode movements = data(adminGet("/inventory/lots/" + outputLot + "/movements", 200));
        assertThat(movements.get(0).get("movementType").asText()).isEqualTo("PRODUCED");

        // Output passes QC; 190 of 200 L made, so the order still waits for 10 L more.
        adminPost("/qc-inspections", Map.of("materialLotId", outputLot, "status", "PASSED"), 201);
        error(adminPostRaw("/sales-orders/" + soId + "/deliver", null).andExpect(status().isConflict()));

        // A second, manual batch of 10 L makes up the difference; then the order ships and is invoiced.
        adminPost("/purchase-orders", Map.of("supplierId", supplierId, "lines", List.of(
                Map.of("productId", acid, "orderedQuantity", 4, "unitPrice", 10),
                Map.of("productId", water, "orderedQuantity", 6, "unitPrice", 1))), 201);
        JsonNode topUpPo = data(adminGet("/purchase-orders", 200));
        long topUp = 0;
        for (JsonNode p : topUpPo) {
            if (p.get("supplierId").asLong() == supplierId && "SENT".equals(p.get("status").asText())) topUp = p.get("id").asLong();
        }
        accept(topUp);
        for (JsonNode line : data(adminGet("/purchase-orders/" + topUp, 200)).get("lines")) {
            long l = id(adminPost("/inventory/receive", Map.of("purchaseOrderId", topUp, "purchaseOrderLineId", line.get("id").asLong()), 201));
            adminPost("/qc-inspections", Map.of("materialLotId", l, "status", "PASSED"), 201);
        }
        long second = id(adminPost("/production-batches", Map.of("productId", cleaner, "quantity", 10), 201));
        adminPost("/production-batches/" + second + "/start", null, 200);
        long secondLot = data(adminPost("/production-batches/" + second + "/complete", Map.of("actualQuantity", 10), 200))
                .get("outputLotId").asLong();
        adminPost("/qc-inspections", Map.of("materialLotId", secondLot, "status", "PASSED"), 201);

        JsonNode delivered = data(adminPost("/sales-orders/" + soId + "/deliver", null, 200));
        assertThat(delivered.get("status").asText()).isEqualTo("DELIVERED");
        JsonNode invoice = data(adminGet("/invoices/sales-order/" + soId, 200));
        assertThat(invoice.get("lines").get(0).get("hsnCode").asText()).isEqualTo("34029099");
        assertMoney(invoice, "grandTotal", "4720");   // 4000 + 18 %
    }

    // ------------------------------------------------------------------ helpers

    /** Records the supplier's acceptance (as staff would after a phone call) so goods can be received. */
    private void accept(long purchaseOrderId) throws Exception {
        adminPost("/purchase-orders/" + purchaseOrderId + "/accept",
                Map.of("deliveryDate", LocalDate.now().plusDays(3).toString()), 200);
    }

    /** Creates a supplier portal login for a supplier and returns its access token. */
    private String supplierLogin(String tag, long supplierId) throws Exception {
        String email = tag + "-" + runId + "@supplier.test";
        adminPost("/admin/users", Map.of("email", email, "password", "Supplier@1234",
                "fullName", "Desk " + tag, "role", "ROLE_SUPPLIER", "supplierId", supplierId), 201);
        return loginAs(email, "Supplier@1234");
    }

    private long supplier(String name, String distanceKm) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("supplierCode", "E2E-" + name + "-" + runId, "name", "Supplier " + name));
        if (distanceKm != null) {
            body.put("distanceKm", new BigDecimal(distanceKm));
        }
        return id(adminPost("/suppliers", body, 201));
    }

    private JsonNode po(String poNumber) throws Exception {
        return data(adminGet("/purchase-orders/po-number/" + poNumber, 200));
    }

    private void addToCatalog(long supplierId, long productId, String unitPrice, String maxSupplyQuantity) throws Exception {
        perform(put(
                        API + "/suppliers/" + supplierId + "/products/" + productId), adminToken,
                Map.of("unitPrice", new BigDecimal(unitPrice), "maxSupplyQuantity", new BigDecimal(maxSupplyQuantity)))
                .andExpect(status().isOk());
    }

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
