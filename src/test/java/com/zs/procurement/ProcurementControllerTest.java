package com.zs.procurement;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.response.ApiResponse;
import com.zs.procurement.controller.MaterialRequirementController;
import com.zs.procurement.controller.PurchaseOrderController;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.service.MaterialRequirementService;
import com.zs.procurement.service.PurchaseOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcurementControllerTest {

    @Mock
    private PurchaseOrderService purchaseOrderService;
    @Mock
    private MaterialRequirementService materialRequirementService;

    @InjectMocks
    private PurchaseOrderController purchaseOrderController;

    private MaterialRequirementController materialRequirementController;

    private PurchaseOrderResponse poResponse;
    private PurchaseOrderRequest poRequest;
    private MaterialRequirementResponse mrpResponse;

    @BeforeEach
    void setUp() {
        materialRequirementController = new MaterialRequirementController(materialRequirementService);

        poResponse = PurchaseOrderResponse.builder()
                .id(1L)
                .poNumber("PO-2001")
                .supplierCode("SUPP-GLOBAL")
                .productCode("CHEM-HCL-37")
                .orderedQuantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .totalAmount(new BigDecimal("9600.00"))
                .status(PurchaseOrderStatus.APPROVED)
                .build();

        poRequest = PurchaseOrderRequest.builder()
                .supplierId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("800.00"))
                .unitPrice(new BigDecimal("12.00"))
                .build();

        mrpResponse = MaterialRequirementResponse.builder()
                .id(10L)
                .requirementNumber("MR-SO-1001")
                .salesOrderId(1L)
                .productCode("CHEM-HCL-37")
                .requiredQuantity(new BigDecimal("1000.00"))
                .shortageQuantity(new BigDecimal("800.00"))
                .status(RequirementStatus.PURCHASE_REQUISITION_RAISED)
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when issuing purchase order")
    void createPurchaseOrder_returns201() {
        when(purchaseOrderService.createPurchaseOrder(poRequest)).thenReturn(poResponse);

        ResponseEntity<ApiResponse<PurchaseOrderResponse>> response = purchaseOrderController.createPurchaseOrder(poRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getPoNumber()).isEqualTo("PO-2001");
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting purchase order by ID")
    void getPurchaseOrderById_returns200() {
        when(purchaseOrderService.getPurchaseOrderById(1L)).thenReturn(poResponse);

        ResponseEntity<ApiResponse<PurchaseOrderResponse>> response = purchaseOrderController.getPurchaseOrderById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when calculating MRP requirements for sales order")
    void getRequirementsBySalesOrder_returns200() {
        when(materialRequirementService.calculateAndGetRequirementsBySalesOrder(1L)).thenReturn(List.of(mrpResponse));

        ResponseEntity<ApiResponse<List<MaterialRequirementResponse>>> response =
                materialRequirementController.getRequirementsBySalesOrder(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
        assertThat(response.getBody().getData().get(0).getShortageQuantity()).isEqualTo(new BigDecimal("800.00"));
    }
}
