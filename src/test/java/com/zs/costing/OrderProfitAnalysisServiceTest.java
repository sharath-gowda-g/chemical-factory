package com.zs.costing;

import org.springframework.test.util.ReflectionTestUtils;
import com.zs.common.enums.LotStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
import com.zs.costing.service.OrderProfitAnalysisService;
import com.zs.costing.service.ProfitCalculationService;
import com.zs.customer.model.Customer;
import com.zs.inventory.model.LotAllocationEntry;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderProfitAnalysisServiceTest {

    @Mock
    private SalesOrderService salesOrderService;

    @Mock
    private ProfitCalculationService profitCalculationService;

    @Mock
    private InventoryStockService inventoryStockService;

    @InjectMocks
    private OrderProfitAnalysisService orderProfitAnalysisService;

    private Product product;
    private SalesOrder order;
    private SalesOrderLine line;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .rawMaterialCost(new BigDecimal("4.00"))
                .productionCost(new BigDecimal("4.00"))
                .standardCost(new BigDecimal("8.00"))
                .build();
        product.setId(1L);

        Customer customer = Customer.builder()
                .customerCode("CUST-01")
                .name("Apex Pharma")
                .build();
        customer.setId(10L);

        order = SalesOrder.builder()
                .orderNumber("SO-500")
                .customer(customer)
                .totalAmount(new BigDecimal("5000.00"))
                .totalCost(new BigDecimal("3750.00"))
                .grossProfit(new BigDecimal("1250.00"))
                .profitMarginPercentage(new BigDecimal("25.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(55L);
        line = SalesOrderLine.builder()
                .product(product)
                .orderedQuantity(new BigDecimal("500.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("10.00"))
                .lineAmount(new BigDecimal("5000.00"))
                .unitCost(new BigDecimal("7.50"))
                .lineCost(new BigDecimal("3750.00"))
                .build();
        line.setId(551L);
        order.addLine(line);
    }

    @Test
    @DisplayName("Open order: analysis is built from the live projection of each line, tagged with order id, number and customer code")
    void getProfitAnalysisBySalesOrder_openOrder_usesProjection() {
        FifoLots stock = FifoLots.EMPTY;
        ProfitCalculationResponse projection = ProfitCalculationResponse.builder()
                .productId(1L)
                .totalRevenue(new BigDecimal("5000.00"))
                .totalCogs(new BigDecimal("4000.00"))
                .totalGrossProfit(new BigDecimal("1000.00"))
                .profitMarginPercentage(new BigDecimal("20.00"))
                .build();

        when(salesOrderService.getSalesOrderEntity(55L)).thenReturn(order);
        when(inventoryStockService.getFifoLots(Set.of(1L))).thenReturn(Map.of(1L, stock));
        when(profitCalculationService.computeProfit(product, line.getOrderedQuantity(), line.getUnitPrice(), stock))
                .thenReturn(projection);

        ProfitCalculationResponse analysis = orderProfitAnalysisService.getProfitAnalysisBySalesOrder(55L);

        // The single line is the live projection; the order level carries its product fields
        assertThat(analysis.getLines()).containsExactly(projection);
        assertThat(projection.getLineNumber()).isEqualTo(1);
        assertThat(projection.getSalesOrderId()).isEqualTo(55L);
        assertThat(analysis.getProductId()).isEqualTo(1L);
        assertThat(analysis.getSalesOrderId()).isEqualTo(55L);
        assertThat(analysis.getOrderNumber()).isEqualTo("SO-500");
        assertThat(analysis.getCustomerCode()).isEqualTo("CUST-01");
        assertThat(analysis.getTotalRevenue()).isEqualByComparingTo("5000.00");
        assertThat(analysis.getTotalCogs()).isEqualByComparingTo("4000.00");
        assertThat(analysis.getTotalGrossProfit()).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("Open two-line order: order totals are the sum of the line projections, without single-product fields")
    void getProfitAnalysisBySalesOrder_openTwoLineOrder_sumsLines() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(2L);
        SalesOrderLine second = SalesOrderLine.builder()
                .product(naoh)
                .orderedQuantity(new BigDecimal("100.00"))
                .unit(UnitOfMeasure.KG)
                .unitPrice(new BigDecimal("30.00"))
                .lineAmount(new BigDecimal("3000.00"))
                .build();
        second.setId(552L);
        order.addLine(second);
        ProfitCalculationResponse hclProjection = ProfitCalculationResponse.builder()
                .productId(1L).totalRevenue(new BigDecimal("5000.00")).totalCogs(new BigDecimal("4000.00")).build();
        ProfitCalculationResponse naohProjection = ProfitCalculationResponse.builder()
                .productId(2L).totalRevenue(new BigDecimal("3000.00")).totalCogs(new BigDecimal("2000.00")).build();

        when(salesOrderService.getSalesOrderEntity(55L)).thenReturn(order);
        when(inventoryStockService.getFifoLots(Set.of(1L, 2L))).thenReturn(Map.of());
        when(profitCalculationService.computeProfit(product, line.getOrderedQuantity(), line.getUnitPrice(), FifoLots.EMPTY))
                .thenReturn(hclProjection);
        when(profitCalculationService.computeProfit(naoh, second.getOrderedQuantity(), second.getUnitPrice(), FifoLots.EMPTY))
                .thenReturn(naohProjection);

        ProfitCalculationResponse analysis = orderProfitAnalysisService.getProfitAnalysisBySalesOrder(55L);

        assertThat(analysis.getLines()).containsExactly(hclProjection, naohProjection);
        assertThat(analysis.getLines()).extracting(ProfitCalculationResponse::getLineNumber).containsExactly(1, 2);
        assertThat(analysis.getTotalRevenue()).isEqualByComparingTo("8000.00");
        assertThat(analysis.getTotalCogs()).isEqualByComparingTo("6000.00");
        assertThat(analysis.getTotalGrossProfit()).isEqualByComparingTo("2000.00");
        assertThat(analysis.getProfitMarginPercentage()).isEqualByComparingTo("25.00");
        assertThat(analysis.getProductId()).isNull();
        assertThat(analysis.getTiers()).isNull();
    }

    @Test
    @DisplayName("Delivered order: uses stored realized totals and builds tiers only from lots allocated to this order's line")
    void getProfitAnalysisBySalesOrder_deliveredOrder_usesStoredTotalsAndMatchingLots() {
        // As loaded from the database: delivered, with its stored realized totals.
        ReflectionTestUtils.setField(order, "status", SalesOrderStatus.DELIVERED);

        LotAllocationEntry consumedA = allocation("LOT-A", 551L, "300", "3.00");
        LotAllocationEntry consumedB = allocation("LOT-B", 551L, "200", "4.00");
        LotAllocationEntry otherLine = allocation("LOT-C", 999L, "100", "9.00");

        when(salesOrderService.getSalesOrderEntity(55L)).thenReturn(order);
        when(inventoryStockService.getAllocationsForOrderLines(Set.of(551L)))
                .thenReturn(Map.of(551L, List.of(consumedA, consumedB), 999L, List.of(otherLine)));

        ProfitCalculationResponse analysis = orderProfitAnalysisService.getProfitAnalysisBySalesOrder(55L);

        assertThat(analysis.getSalesOrderId()).isEqualTo(55L);
        assertThat(analysis.getOrderNumber()).isEqualTo("SO-500");
        assertThat(analysis.getCustomerCode()).isEqualTo("CUST-01");
        // Stored realized totals win over recomputation
        assertThat(analysis.getTotalCogs()).isEqualByComparingTo("3750.00");
        assertThat(analysis.getTotalGrossProfit()).isEqualByComparingTo("1250.00");
        assertThat(analysis.getProfitMarginPercentage()).isEqualByComparingTo("25.00");
        assertThat(analysis.getBlendedUnitCost()).isEqualByComparingTo("7.50");
        assertThat(analysis.getShortageQuantity()).isEqualByComparingTo("0");

        assertThat(analysis.getTiers()).extracting(ProfitTier::getTierName)
                .containsExactly("Fulfilled Lot (LOT-A)", "Fulfilled Lot (LOT-B)");
        assertThat(analysis.getTiers()).extracting(ProfitTier::getQuantity)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("300"), new BigDecimal("200"));
        // Raw: 300*3 + 200*4 = 1700
        assertThat(analysis.getTotalRawMaterialCost()).isEqualByComparingTo("1700");
        verifyNoInteractions(profitCalculationService);
    }

    private LotAllocationEntry allocation(String lotNumber, Long salesOrderLineId, String quantity, String unitCost) {
        MaterialLot lot = MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .quantity(BigDecimal.ZERO)
                .unitCost(new BigDecimal(unitCost))
                .status(LotStatus.CONSUMED)
                .build();
        return LotAllocationEntry.builder()
                .materialLot(lot)
                .salesOrderLineId(salesOrderLineId)
                .quantity(new BigDecimal(quantity))
                .unitCost(new BigDecimal(unitCost))
                .build();
    }
}
