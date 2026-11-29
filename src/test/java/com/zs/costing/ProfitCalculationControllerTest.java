package com.zs.costing;

import com.zs.common.response.ApiResponse;
import com.zs.costing.controller.ProfitCalculationController;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.OrderProfitAnalysisService;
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
class ProfitCalculationControllerTest {

    @Mock
    private OrderProfitAnalysisService orderProfitAnalysisService;

    @InjectMocks
    private ProfitCalculationController profitCalculationController;

    private ProfitCalculationResponse orderAnalysisResponse;

    @BeforeEach
    void setUp() {
        orderAnalysisResponse = ProfitCalculationResponse.builder()
                .salesOrderId(10L)
                .orderNumber("SO-1001")
                .customerCode("CUST-APEX")
                .productId(1L)
                .productCode("CHEM-HCL-37")
                .totalRevenue(new BigDecimal("5000.00"))
                .totalCogs(new BigDecimal("4400.00"))
                .totalGrossProfit(new BigDecimal("600.00"))
                .profitMarginPercentage(new BigDecimal("12.00"))
                .build();
    }

    @Test
    @DisplayName("Should retrieve sales order profit analysis by ID")
    void getSalesOrderProfitAnalysis_success() {
        when(orderProfitAnalysisService.getProfitAnalysisBySalesOrder(10L)).thenReturn(orderAnalysisResponse);

        ResponseEntity<ApiResponse<ProfitCalculationResponse>> result =
                profitCalculationController.getSalesOrderProfitAnalysis(10L);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().isSuccess()).isTrue();
        assertThat(result.getBody().getData().getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should list all sales order profit analyses")
    void getAllSalesOrderProfitAnalyses_success() {
        when(orderProfitAnalysisService.getAllOrderProfitAnalyses()).thenReturn(List.of(orderAnalysisResponse));

        ResponseEntity<ApiResponse<List<ProfitCalculationResponse>>> result =
                profitCalculationController.getAllSalesOrderProfitAnalyses();

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isNotNull();
        assertThat(result.getBody().isSuccess()).isTrue();
        assertThat(result.getBody().getData()).hasSize(1);
    }
}
