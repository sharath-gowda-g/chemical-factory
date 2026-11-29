package com.zs;

import com.zs.common.enums.InspectionStatus;
import com.zs.common.enums.LotStatus;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.service.CustomerService;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.service.InventoryService;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.service.MaterialRequirementService;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.service.QualityInspectionService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration test of the full chemical manufacturing lifecycle.
 * Executes direct service invocations with @BeforeEach test fixture setup (no MockMvc).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class ChemicalFactoryFlowIntegrationTest {

    @Autowired
    private ProductService productService;
    @Autowired
    private CustomerService customerService;
    @Autowired
    private SupplierService supplierService;
    @Autowired
    private SalesOrderService salesOrderService;
    @Autowired
    private MaterialRequirementService materialRequirementService;
    @Autowired
    private PurchaseOrderService purchaseOrderService;
    @Autowired
    private InventoryService inventoryService;
    @Autowired
    private QualityInspectionService qualityInspectionService;

    private String runId;

    @BeforeEach
    void setUp() {
        runId = String.valueOf(System.currentTimeMillis()).substring(6);
    }

    @Test
    @DisplayName("Execute Full 8-Step Chemical Manufacturing Flow End-to-End")
    void executeFullChemicalLifecycleFlow() {
        // Step 1: Create Chemical Product
        ProductResponse product = productService.createProduct(ProductRequest.builder()
                .code("CHEM-" + runId)
                .name("Sulfuric Acid 98% Reagent")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(BigDecimal.ZERO)
                .standardCost(new BigDecimal("18.50"))
                .build());

        assertThat(product).isNotNull();
        assertThat(product.getId()).isNotNull();
        assertThat(product.getCode()).isEqualTo("CHEM-" + runId);

        // Step 2: Onboard Customer
        CustomerResponse customer = customerService.createCustomer(CustomerRequest.builder()
                .customerCode("CUST-" + runId)
                .name("Apex Pharma Labs")
                .email("orders@" + runId + ".com")
                .address("100 Bio Science Blvd")
                .build());

        assertThat(customer).isNotNull();
        assertThat(customer.getId()).isNotNull();

        // Step 3: Register Supplier
        var supplier = supplierService.createSupplier(com.zs.supplier.dto.SupplierRequest.builder()
                .supplierCode("SUPP-" + runId)
                .name("Global Acids Refinery")
                .build());

        assertThat(supplier).isNotNull();

        // Step 4: Create Sales Order (Demand of 500L)
        SalesOrderResponse salesOrder = salesOrderService.createSalesOrder(SalesOrderRequest.builder()
                .orderNumber("SO-" + runId)
                .customerId(customer.getId())
                .productId(product.getId())
                .orderedQuantity(new BigDecimal("500.00"))
                .unitPrice(new BigDecimal("35.00"))
                .build());

        assertThat(salesOrder).isNotNull();
        assertThat(salesOrder.getTotalAmount()).isEqualByComparingTo(new BigDecimal("17500.00"));
        assertThat(salesOrder.getUnitCost()).isEqualByComparingTo(new BigDecimal("18.50"));
        assertThat(salesOrder.getTotalCost()).isEqualByComparingTo(new BigDecimal("9250.00"));
        assertThat(salesOrder.getGrossProfit()).isEqualByComparingTo(new BigDecimal("8250.00"));
        assertThat(salesOrder.getProfitMarginPercentage()).isEqualByComparingTo(new BigDecimal("47.14"));
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);

        // Step 5: Calculate MRP Shortage (500L demanded - 0L in stock = 500L shortage)
        List<MaterialRequirementResponse> requirements = materialRequirementService
                .calculateAndGetRequirementsBySalesOrder(salesOrder.getId());

        assertThat(requirements).hasSize(1);
        MaterialRequirementResponse req = requirements.get(0);
        assertThat(req.getShortageQuantity()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(req.getStatus()).isEqualTo(RequirementStatus.PURCHASE_REQUISITION_RAISED);

        // The supplier must list the chemical in its catalog before it can be ordered from.
        supplierService.saveCatalogEntry(supplier.getId(), product.getId(), com.zs.supplier.dto.SupplierProductRequest.builder()
                .unitPrice(new BigDecimal("18.50"))
                .maxSupplyQuantity(new BigDecimal("1000"))
                .build());

        // Step 6: Issue Purchase Order for 500L Shortage to Approved Supplier
        PurchaseOrderResponse po = purchaseOrderService.createPurchaseOrder(PurchaseOrderRequest.builder()
                .poNumber("PO-" + runId)
                .supplierId(supplier.getId())
                .productId(product.getId())
                .orderedQuantity(new BigDecimal("500.00"))
                .unitPrice(new BigDecimal("18.50"))
                .build());

        assertThat(po).isNotNull();
        assertThat(po.getTotalAmount()).isEqualByComparingTo(new BigDecimal("9250.00"));
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.SENT);

        // Step 6b: The supplier accepts the order with a delivery date (supplier portal)
        po = purchaseOrderService.acceptBySupplier(po.getId(), supplier.getId(), java.time.LocalDate.now().plusDays(3), null);
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.ACCEPTED);

        // Step 7: Receive PO Shipment into QUARANTINE Bay
        MaterialLotResponse lot = inventoryService.receiveLot(ReceiveLotRequest.builder()
                .purchaseOrderId(po.getId())
                .build());

        assertThat(lot).isNotNull();
        assertThat(lot.getStatus()).isEqualTo(LotStatus.QUARANTINE); // Safety isolation enforced
        assertThat(lot.getQuantity()).isEqualByComparingTo(new BigDecimal("500.00"));

        // Step 8: QC Lab Assay & Certificate of Analysis (COA) Release
        QualityInspectionResponse qc = qualityInspectionService.createInspection(QualityInspectionRequest.builder()
                .inspectionNumber("QC-" + runId)
                .materialLotId(lot.getId())
                .purityPercentage(new BigDecimal("99.60"))
                .phValue(new BigDecimal("1.20"))
                .inspector("Dr. E. Vance")
                .status(InspectionStatus.PASSED)
                .remarks("High purity verified. Passed for production.")
                .build());

        assertThat(qc).isNotNull();
        assertThat(qc.getStatus()).isEqualTo(InspectionStatus.PASSED);
        assertThat(qc.getCertificateOfAnalysisNumber()).isNotNull();

        // Verify lot status is now RELEASED in the warehouse
        MaterialLotResponse releasedLot = inventoryService.getLotById(lot.getId());
        assertThat(releasedLot.getStatus()).isEqualTo(LotStatus.RELEASED);

        // Step 9: Deliver & Dispatch Sales Order to Customer (Consumes Released Inventory)
        SalesOrderResponse deliveredOrder = salesOrderService.deliverSalesOrder(salesOrder.getId());
        assertThat(deliveredOrder).isNotNull();
        assertThat(deliveredOrder.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);

        // Verify inventory lot is now consumed/reduced
        MaterialLotResponse consumedLot = inventoryService.getLotById(lot.getId());
        assertThat(consumedLot.getQuantity()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(consumedLot.getStatus()).isEqualTo(LotStatus.CONSUMED);
        assertThat(releasedLot.getLocation()).isEqualTo("Main Chemical Warehouse Bay-1");
    }
}
