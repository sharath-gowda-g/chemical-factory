package com.zs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zs.customer.dto.CustomerRequest;
import com.zs.inventory.dto.GoodsReceiptItemRequest;
import com.zs.inventory.dto.GoodsReceiptRequest;
import com.zs.procurement.dto.PurchaseOrderItemRequest;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.product.dto.ProductRequest;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.sales.dto.SalesOrderItemRequest;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.supplier.dto.SupplierRequest;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class ChemicalFactoryFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String RUN_ID = String.valueOf(System.currentTimeMillis()).substring(7);
    private static final String PRODUCT_CODE = "CHEM-" + RUN_ID;
    private static final String CUSTOMER_CODE = "CUST-" + RUN_ID;
    private static final String SUPPLIER_CODE = "SUPP-" + RUN_ID;
    private static final String SALES_ORDER_NUM = "SO-" + RUN_ID;
    private static final String PO_NUM = "PO-" + RUN_ID;
    private static final String GRN_NUM = "GRN-" + RUN_ID;
    private static final String QC_NUM = "QC-" + RUN_ID;

    private static Long createdProductId;
    private static Long createdCustomerId;
    private static Long createdSupplierId;
    private static Long createdSalesOrderId;
    private static Long createdPurchaseOrderId;
    private static Long createdMaterialLotId;

    @Test
    @Order(1)
    void step1_createProduct_minimalPayloadWithDefaults() throws Exception {
        ProductRequest productRequest = ProductRequest.builder()
                .code(PRODUCT_CODE)
                .name("Hydrochloric Acid 37%")
                .casNumber("7647-01-0")
                .safetyStockQuantity(new BigDecimal("200.00"))
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(productRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.code", is(PRODUCT_CODE)))
                .andExpect(jsonPath("$.data.casNumber", is("7647-01-0")))
                .andExpect(jsonPath("$.data.unitOfMeasure", is("LITER")))
                .andReturn();

        Number id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        createdProductId = id.longValue();
    }

    @Test
    @Order(2)
    void step2_createCustomer_minimalPayloadWithDefaults() throws Exception {
        CustomerRequest customerRequest = CustomerRequest.builder()
                .customerCode(CUSTOMER_CODE)
                .name("Apex Chemical Solutions Ltd")
                .email("contact." + RUN_ID + "@apexchem.com")
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(customerRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.customerCode", is(CUSTOMER_CODE)))
                .andExpect(jsonPath("$.data.paymentTermsDays", is(30)))
                .andReturn();

        Number id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        createdCustomerId = id.longValue();
    }

    @Test
    @Order(3)
    void step3_createSupplier_minimalPayloadWithDefaults() throws Exception {
        SupplierRequest supplierRequest = SupplierRequest.builder()
                .supplierCode(SUPPLIER_CODE)
                .name("Global Reagents & Acid Corp")
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(supplierRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.supplierCode", is(SUPPLIER_CODE)))
                .andExpect(jsonPath("$.data.isApproved", is(true)))
                .andReturn();

        Number id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        createdSupplierId = id.longValue();
    }

    @Test
    @Order(4)
    void step4_createSalesOrder_cleanPayloadWithDefaults() throws Exception {
        SalesOrderItemRequest item = SalesOrderItemRequest.builder()
                .productId(createdProductId)
                .orderedQuantity(new BigDecimal("1000.00"))
                .unitPrice(new BigDecimal("25.00"))
                .build();

        SalesOrderRequest orderRequest = SalesOrderRequest.builder()
                .orderNumber(SALES_ORDER_NUM)
                .customerId(createdCustomerId)
                .items(List.of(item))
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/sales-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orderRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.orderNumber", is(SALES_ORDER_NUM)))
                .andExpect(jsonPath("$.data.totalAmount", is(25000.00)))
                .andExpect(jsonPath("$.data.currency", is("USD")))
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andReturn();

        Number id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        createdSalesOrderId = id.longValue();
    }

    @Test
    @Order(5)
    void step5_calculateMaterialRequirements() throws Exception {
        mockMvc.perform(get("/api/v1/material-requirements/{salesOrderId}", createdSalesOrderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.data[0].salesOrderId", is(createdSalesOrderId.intValue())))
                .andExpect(jsonPath("$.data[0].productCode", is(PRODUCT_CODE)))
                .andExpect(jsonPath("$.data[0].requiredQuantity", is(1000.00)))
                .andExpect(jsonPath("$.data[0].shortageQuantity", is(800.00)))
                .andExpect(jsonPath("$.data[0].status", is("PURCHASE_REQUISITION_RAISED")));
    }

    @Test
    @Order(6)
    void step6_createPurchaseOrder_cleanPayloadWithDefaults() throws Exception {
        PurchaseOrderItemRequest item = PurchaseOrderItemRequest.builder()
                .productId(createdProductId)
                .orderedQuantity(new BigDecimal("800.00")) // Buy 800L shortage
                .unitPrice(new BigDecimal("12.00"))
                .build();

        PurchaseOrderRequest poRequest = PurchaseOrderRequest.builder()
                .poNumber(PO_NUM)
                .supplierId(createdSupplierId)
                .items(List.of(item))
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/purchase-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(poRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.poNumber", is(PO_NUM)))
                .andExpect(jsonPath("$.data.totalAmount", is(9600.00)))
                .andExpect(jsonPath("$.data.status", is("APPROVED")))
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andReturn();

        Number id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        createdPurchaseOrderId = id.longValue();
    }

    @Test
    @Order(7)
    void step7_receiveGoods_placesLotInQuarantine() throws Exception {
        // Warehouse receives the 800 L raw material shipment
        GoodsReceiptItemRequest item = GoodsReceiptItemRequest.builder()
                .productId(createdProductId)
                .quantity(new BigDecimal("800.00"))
                .supplierLotNumber("SUPP-BATCH-" + RUN_ID)
                .build();

        GoodsReceiptRequest grnRequest = GoodsReceiptRequest.builder()
                .grnNumber(GRN_NUM)
                .purchaseOrderId(createdPurchaseOrderId)
                .items(List.of(item))
                .build();

        MvcResult result = mockMvc.perform(post("/api/v1/goods-receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(grnRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.grnNumber", is(GRN_NUM)))
                .andExpect(jsonPath("$.data.lots", hasSize(1)))
                .andExpect(jsonPath("$.data.lots[0].status", is("QUARANTINE"))) // Verified Quarantine!
                .andExpect(jsonPath("$.data.lots[0].quantity", is(800.00)))
                .andReturn();

        Number lotId = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.lots[0].id");
        createdMaterialLotId = lotId.longValue();
    }

    @Test
    @Order(8)
    void step8_qualityControlInspection_passesAndReleasesLot() throws Exception {
        // QC Lab tests the quarantined lot and releases it with COA
        QualityInspectionRequest qcRequest = QualityInspectionRequest.builder()
                .inspectionNumber(QC_NUM)
                .materialLotId(createdMaterialLotId)
                .purityPercentage(new BigDecimal("99.40"))
                .phValue(new BigDecimal("0.35"))
                .remarks("High purity verified. Chemical conforms to safety specs.")
                .build();

        mockMvc.perform(post("/api/v1/qc-inspections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(qcRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.inspectionNumber", is(QC_NUM)))
                .andExpect(jsonPath("$.data.status", is("PASSED")))
                .andExpect(jsonPath("$.data.certificateOfAnalysisNumber", notNullValue()))
                .andExpect(jsonPath("$.data.purityPercentage", is(99.40)));

        // Verify the lot status in DB is now RELEASED
        mockMvc.perform(get("/api/v1/goods-receipts/lots/{id}", createdMaterialLotId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("RELEASED")))
                .andExpect(jsonPath("$.data.location", is("Main Chemical Warehouse Bay-1")));
    }
}
