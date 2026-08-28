package com.zs.costing;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.costing.dto.OrderProfitAnalysisResponse;
import com.zs.costing.dto.ProfitCalculationRequest;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitTierItem;
import com.zs.costing.service.ProfitCalculationService;
import com.zs.customer.model.Customer;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfitCalculationServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private MaterialLotRepository materialLotRepository;

    @Mock
    private SalesOrderRepository salesOrderRepository;

    @InjectMocks
    private ProfitCalculationService profitCalculationService;

    private Product product;
    private Customer customer;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .rawMaterialCost(new BigDecimal("4.00"))
                .productionCost(new BigDecimal("4.00"))
                .standardCost(new BigDecimal("8.00"))
                .benchmarkSellingPrice(new BigDecimal("12.00"))
                .build();
        product.setId(1L);

        customer = Customer.builder()
                .customerCode("CUST-01")
                .name("Apex Pharma")
                .build();
        customer.setId(10L);
    }

    @Test
    @DisplayName("Should accurately calculate tiered profit when 100L ready stock @ Rs 8 cost (Rs 4 raw + Rs 4 prod) and 400L shortage @ Rs 9 cost (Rs 5 raw + Rs 4 prod) are sold @ Rs 10")
    void calculateProfit_exactTieredShortageScenario_soldAt10() {
        // 100L ready stock produced from raw materials bought at Rs 4.00/L
        MaterialLot readyLot = MaterialLot.builder()
                .lotNumber("LOT-HCL-READY-100")
                .product(product)
                .quantity(new BigDecimal("100.00"))
                .unitCost(new BigDecimal("4.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.RELEASED)
                .build();

        ProfitCalculationRequest request = ProfitCalculationRequest.builder()
                .productId(1L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitSellPrice(new BigDecimal("10.00"))
                .shortageRawMaterialCost(new BigDecimal("5.00")) // Supplier charges Rs 5.00 for shortage
                .currency("INR")
                .build();

        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(materialLotRepository.findByProductIdAndStatusOrderByCreatedAtAsc(1L, LotStatus.RELEASED))
                .thenReturn(List.of(readyLot));

        ProfitCalculationResponse response = profitCalculationService.calculateProfit(request);

        assertThat(response).isNotNull();
        assertThat(response.getOrderedQuantity()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(response.getAvailableStockQuantity()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(response.getShortageQuantity()).isEqualByComparingTo(new BigDecimal("400.00"));

        // Revenue: 500 L * Rs 10 = Rs 5,000.00
        assertThat(response.getTotalRevenue()).isEqualByComparingTo(new BigDecimal("5000.00"));

        // Total Raw Material Cost: (100 * Rs 4) + (400 * Rs 5) = Rs 400 + Rs 2000 = Rs 2400.00
        assertThat(response.getTotalRawMaterialCost()).isEqualByComparingTo(new BigDecimal("2400.00"));

        // Total Production Processing Cost: 500 * Rs 4 = Rs 2000.00
        assertThat(response.getTotalProductionCost()).isEqualByComparingTo(new BigDecimal("2000.00"));

        // Total COGS: Rs 2400 + Rs 2000 = Rs 4400.00
        assertThat(response.getTotalCogs()).isEqualByComparingTo(new BigDecimal("4400.00"));

        // Blended Unit Cost: Rs 4400 / 500 = Rs 8.80 / L
        assertThat(response.getBlendedUnitCost()).isEqualByComparingTo(new BigDecimal("8.80"));

        // Total Gross Profit: Rs 5000 - Rs 4400 = Rs 600.00
        assertThat(response.getTotalGrossProfit()).isEqualByComparingTo(new BigDecimal("600.00"));

        // Margin %: (600 / 5000) * 100 = 12.0%
        assertThat(response.getProfitMarginPercentage()).isEqualByComparingTo(new BigDecimal("12.00"));

        // Verify Tiers
        assertThat(response.getTiers()).hasSize(2);

        // Tier 1 (Existing 100 L Stock):
        // Unit Cost = Rs 4 (raw) + Rs 4 (prod) = Rs 8.00/L
        // Unit Profit = Rs 10 - Rs 8 = Rs 2.00 / L profit
        // Total Tier Profit = 100 * Rs 2 = Rs 200.00
        ProfitTierItem tier1 = response.getTiers().get(0);
        assertThat(tier1.getQuantity()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(tier1.getTotalUnitCost()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(tier1.getUnitProfit()).isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat(tier1.getTotalProfit()).isEqualByComparingTo(new BigDecimal("200.00"));

        // Tier 2 (Shortage 400 L Replenishment):
        // Unit Cost = Rs 5 (raw) + Rs 4 (prod) = Rs 9.00/L
        // Unit Profit = Rs 10 - Rs 9 = Rs 1.00 / L profit
        // Total Tier Profit = 400 * Rs 1 = Rs 400.00
        ProfitTierItem tier2 = response.getTiers().get(1);
        assertThat(tier2.getQuantity()).isEqualByComparingTo(new BigDecimal("400.00"));
        assertThat(tier2.getTotalUnitCost()).isEqualByComparingTo(new BigDecimal("9.00"));
        assertThat(tier2.getUnitProfit()).isEqualByComparingTo(new BigDecimal("1.00"));
        assertThat(tier2.getTotalProfit()).isEqualByComparingTo(new BigDecimal("400.00"));

        // Sum of tier profits = Rs 200 (Tier 1) + Rs 400 (Tier 2) = Rs 600.00
        assertThat(tier1.getTotalProfit().add(tier2.getTotalProfit())).isEqualByComparingTo(new BigDecimal("600.00"));
    }

    @Test
    @DisplayName("Should accurately calculate tiered profit when 100L ready stock and 400L shortage are sold @ Rs 12")
    void calculateProfit_exactTieredShortageScenario_soldAt12() {
        MaterialLot readyLot = MaterialLot.builder()
                .lotNumber("LOT-HCL-READY-100")
                .product(product)
                .quantity(new BigDecimal("100.00"))
                .unitCost(new BigDecimal("4.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.RELEASED)
                .build();

        ProfitCalculationRequest request = ProfitCalculationRequest.builder()
                .productId(1L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitSellPrice(new BigDecimal("12.00"))
                .shortageRawMaterialCost(new BigDecimal("5.00"))
                .currency("INR")
                .build();

        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(materialLotRepository.findByProductIdAndStatusOrderByCreatedAtAsc(1L, LotStatus.RELEASED))
                .thenReturn(List.of(readyLot));

        ProfitCalculationResponse response = profitCalculationService.calculateProfit(request);

        // Revenue: 500 * Rs 12 = Rs 6,000.00
        assertThat(response.getTotalRevenue()).isEqualByComparingTo(new BigDecimal("6000.00"));
        // Total COGS: Rs 4,400.00
        assertThat(response.getTotalCogs()).isEqualByComparingTo(new BigDecimal("4400.00"));
        // Total Gross Profit: Rs 6,000 - Rs 4,400 = Rs 1,600.00
        assertThat(response.getTotalGrossProfit()).isEqualByComparingTo(new BigDecimal("1600.00"));

        // Tier 1 Profit (100L @ Rs 12 - Rs 8 = Rs 4/L profit -> Rs 400)
        assertThat(response.getTiers().get(0).getUnitProfit()).isEqualByComparingTo(new BigDecimal("4.00"));
        assertThat(response.getTiers().get(0).getTotalProfit()).isEqualByComparingTo(new BigDecimal("400.00"));

        // Tier 2 Profit (400L @ Rs 12 - Rs 9 = Rs 3/L profit -> Rs 1200)
        assertThat(response.getTiers().get(1).getUnitProfit()).isEqualByComparingTo(new BigDecimal("3.00"));
        assertThat(response.getTiers().get(1).getTotalProfit()).isEqualByComparingTo(new BigDecimal("1200.00"));
    }

    @Test
    @DisplayName("Should analyze profit breakdown for an existing Sales Order")
    void getProfitAnalysisBySalesOrder_success() {
        SalesOrder order = SalesOrder.builder()
                .orderNumber("SO-500")
                .customer(customer)
                .product(product)
                .orderedQuantity(new BigDecimal("500.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("10.00"))
                .totalAmount(new BigDecimal("5000.00"))
                .unitCost(new BigDecimal("8.00"))
                .totalCost(new BigDecimal("4000.00"))
                .grossProfit(new BigDecimal("1000.00"))
                .profitMarginPercentage(new BigDecimal("20.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(55L);

        when(salesOrderRepository.findById(55L)).thenReturn(Optional.of(order));
        when(materialLotRepository.findByProductIdAndStatusOrderByCreatedAtAsc(1L, LotStatus.RELEASED))
                .thenReturn(List.of());

        OrderProfitAnalysisResponse analysis = profitCalculationService.getProfitAnalysisBySalesOrder(55L);

        assertThat(analysis).isNotNull();
        assertThat(analysis.getSalesOrderId()).isEqualTo(55L);
        assertThat(analysis.getOrderNumber()).isEqualTo("SO-500");
        assertThat(analysis.getCostBreakdown()).isNotNull();
    }
}
