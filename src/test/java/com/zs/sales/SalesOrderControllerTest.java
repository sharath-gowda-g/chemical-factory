package com.zs.sales;

import com.zs.fulfillment.service.SalesOrderPlacementService;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.response.ApiResponse;
import com.zs.sales.controller.SalesOrderController;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.service.SalesOrderService;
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
class SalesOrderControllerTest {

    @Mock
    private SalesOrderService salesOrderService;

    @Mock
    private SalesOrderPlacementService salesOrderPlacementService;

    @InjectMocks
    private SalesOrderController salesOrderController;

    private SalesOrderResponse salesOrderResponse;
    private SalesOrderRequest salesOrderRequest;

    @BeforeEach
    void setUp() {
        salesOrderResponse = SalesOrderResponse.builder()
                .id(1L)
                .orderNumber("SO-1001")
                .customerCode("CUST-APEX")
                .productCode("CHEM-HCL-37")
                .orderedQuantity(new BigDecimal("500.00"))
                .unit(UnitOfMeasure.LITER)
                .totalAmount(new BigDecimal("12500.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();

        salesOrderRequest = SalesOrderRequest.builder()
                .customerId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitPrice(new BigDecimal("25.00"))
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when creating sales order")
    void createSalesOrder_returns201() {
        when(salesOrderPlacementService.placeStaffOrder(salesOrderRequest)).thenReturn(salesOrderResponse);

        ResponseEntity<ApiResponse<SalesOrderResponse>> response = salesOrderController.createSalesOrder(salesOrderRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting sales order by ID")
    void getSalesOrderById_returns200() {
        when(salesOrderService.getSalesOrderById(1L)).thenReturn(salesOrderResponse);

        ResponseEntity<ApiResponse<SalesOrderResponse>> response = salesOrderController.getSalesOrderById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when delivering sales order")
    void deliverSalesOrder_returns200() {
        SalesOrderResponse deliveredResponse = SalesOrderResponse.builder()
                .id(1L)
                .orderNumber("SO-1001")
                .status(SalesOrderStatus.DELIVERED)
                .build();
        when(salesOrderService.deliverSalesOrder(1L)).thenReturn(deliveredResponse);

        ResponseEntity<ApiResponse<SalesOrderResponse>> response = salesOrderController.deliverSalesOrder(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }
}
