package com.zs.costing;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.ProfitCalculationResponse.ProfitTier;
import com.zs.costing.service.OrderProfitAnalysisService;
import com.zs.costing.service.ProfitCalculationService;
import com.zs.customer.model.Customer;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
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
                .product(product)
                .orderedQuantity(new BigDecimal("500.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("10.00"))
                .totalAmount(new BigDecimal("5000.00"))
                .unitCost(new BigDecimal("7.50"))
                .totalCost(new BigDecimal("3750.00"))
                .grossProfit(new BigDecimal("1250.00"))
                .profitMarginPercentage(new BigDecimal("25.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(55L);
    }

    @Test
    @DisplayName("Open order: analysis is the live projection tagged with order id, number and customer code")
    void getProfitAnalysisBySalesOrder_openOrder_usesProjection() {
        FifoLots stock = FifoLots.EMPTY;
        ProfitCalculationResponse projection = ProfitCalculationResponse.builder()
                .productId(1L)
                .totalRevenue(new BigDecimal("5000.00"))
                .totalCogs(new BigDecimal("4000.00"))
                .build();

        when(salesOrderService.getSalesOrderEntity(55L)).thenReturn(order);
        when(inventoryStockService.getFifoLots(1L)).thenReturn(stock);
        when(profitCalculationService.computeProfit(product, order.getOrderedQuantity(), order.getUnitPrice(), stock))
                .thenReturn(projection);

        ProfitCalculationResponse analysis = orderProfitAnalysisService.getProfitAnalysisBySalesOrder(55L);

        assertThat(analysis).isSameAs(projection);
        assertThat(analysis.getSalesOrderId()).isEqualTo(55L);
        assertThat(analysis.getOrderNumber()).isEqualTo("SO-500");
        assertThat(analysis.getCustomerCode()).isEqualTo("CUST-01");
        assertThat(analysis.getTotalRevenue()).isEqualByComparingTo("5000.00");
    }

    @Test
    @DisplayName("Delivered order: uses stored realized totals and builds tiers only from lots consumed for this order")
    void getProfitAnalysisBySalesOrder_deliveredOrder_usesStoredTotalsAndMatchingLots() {
        order.setStatus(SalesOrderStatus.DELIVERED);

        MaterialLot consumedA = lot("LOT-A", "Dispatched / Consumed for SO-500", "300", "3.00");
        MaterialLot consumedB = lot("LOT-B", "Dispatched / Consumed for SO-500", "200", "4.00");
        MaterialLot otherOrder = lot("LOT-C", "Dispatched / Consumed for SO-999", "100", "9.00");
        MaterialLot inWarehouse = lot("LOT-D", "Main Chemical Warehouse Bay-1", "100", "9.00");

        when(salesOrderService.getSalesOrderEntity(55L)).thenReturn(order);
        when(inventoryStockService.getAllLotsByProduct(Set.of(1L)))
                .thenReturn(Map.of(1L, List.of(consumedA, otherOrder, consumedB, inWarehouse)));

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

    private MaterialLot lot(String lotNumber, String location, String poQuantity, String unitCost) {
        PurchaseOrder po = PurchaseOrder.builder()
                .orderedQuantity(new BigDecimal(poQuantity))
                .build();
        return MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .purchaseOrder(po)
                .quantity(BigDecimal.ZERO)
                .unitCost(new BigDecimal(unitCost))
                .status(LotStatus.CONSUMED)
                .location(location)
                .build();
    }
}
