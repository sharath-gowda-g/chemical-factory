package com.zs.costing;

import com.zs.common.response.ApiResponse;
import com.zs.costing.controller.ProfitCalculationController;
import com.zs.costing.dto.OrderProfitAnalysisResponse;
import com.zs.costing.dto.ProfitCalculationRequest;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.ProfitCalculationService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfitCalculationControllerTest {

    @Mock
    private ProfitCalculationService profitCalculationService;

    @InjectMocks
    private ProfitCalculationController profitCalculationController;

    private ProfitCalculationRequest request;
    private ProfitCalculationResponse response;
    private OrderProfitAnalysisResponse analysisResponse;

    @BeforeEach
    void setUp() {
        request = ProfitCalculationRequest.builder()
                .productId(1L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitSellPrice(new BigDecimal("10.00"))
                .shortageRawMaterialCost(new BigDecimal("5.00"))
                .currency("INR")
                .build();

        response = ProfitCalculationResponse.builder()
                .productId(1L)
                .productCode("CHEM-HCL-37")
                .orderedQuantity(new BigDecimal("500.00"))
                .unitSellPrice(new BigDecimal("10.00"))
                .totalRevenue(new BigDecimal("5000.00"))
                .totalCogs(new BigDecimal("4400.00"))
                .totalGrossProfit(new BigDecimal("600.00"))
                .profitMarginPercentage(new BigDecimal("12.00"))
                .currency("INR")
                .build();

        analysisResponse = OrderProfitAnalysisResponse.builder()
                .salesOrderId(10L)
                .orderNumber("SO-1001")
                .customerCode("CUST-APEX")
                .productCode("CHEM-HCL-37")
                .totalAmount(new BigDecimal("5000.00"))
                .totalCost(new BigDecimal("4400.00"))
                .grossProfit(new BigDecimal("600.00"))
                .profitMarginPercentage(new BigDecimal("12.00"))
                .costBreakdown(response)
                .build();
    }

    @Test
    @DisplayName("Should simulate profit calculation successfully")
    void simulateProfitCalculation_success() {
        when(profitCalculationService.calculateProfit(any(ProfitCalculationRequest.class))).thenReturn(response);

        ResponseEntity<ApiResponse<ProfitCalculationResponse>> result =
                profitCalculationController.simulateProfitCalculation(request);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().isSuccess()).isTrue();
        assertThat(result.getBody().getData().getTotalGrossProfit()).isEqualByComparingTo(new BigDecimal("600.00"));
    }

    @Test
    @DisplayName("Should retrieve sales order profit analysis by ID")
    void getSalesOrderProfitAnalysis_success() {
        when(profitCalculationService.getProfitAnalysisBySalesOrder(10L)).thenReturn(analysisResponse);

        ResponseEntity<ApiResponse<OrderProfitAnalysisResponse>> result =
                profitCalculationController.getSalesOrderProfitAnalysis(10L);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().getData().getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should list all sales order profit analyses")
    void getAllSalesOrderProfitAnalyses_success() {
        when(profitCalculationService.getAllOrderProfitAnalyses()).thenReturn(List.of(analysisResponse));

        ResponseEntity<ApiResponse<List<OrderProfitAnalysisResponse>>> result =
                profitCalculationController.getAllSalesOrderProfitAnalyses();

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().getData()).hasSize(1);
    }
}
