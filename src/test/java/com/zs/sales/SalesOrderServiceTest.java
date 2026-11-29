package com.zs.sales;

import com.zs.common.dto.OrderLineRequest;
import com.zs.common.enums.LotStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.ProfitCalculationService;
import com.zs.customer.model.Customer;
import com.zs.customer.service.CustomerService;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.LotAllocation;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.repository.SalesOrderLineRepository;
import com.zs.sales.repository.SalesOrderRepository;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalesOrderServiceTest {

    @Mock
    private SalesOrderRepository salesOrderRepository;
    @Mock
    private SalesOrderLineRepository salesOrderLineRepository;
    @Mock
    private CustomerService customerService;
    @Mock
    private ProductService productService;
    @Mock
    private InventoryStockService inventoryStockService;
    @Mock
    private ProfitCalculationService profitCalculationService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private SalesOrderService salesOrderService;

    /** Real costing engine used to compute realized figures; it needs no stock access for that. */
    private final ProfitCalculationService costingEngine = new ProfitCalculationService(null);

    private Customer customer;
    private Product product;
    private SalesOrder salesOrder;
    private SalesOrderLine salesOrderLine;
    private SalesOrderRequest salesOrderRequest;

    @BeforeEach
    void setUp() {
        customer = Customer.builder()
                .customerCode("CUST-APEX")
                .name("Apex Pharma")
                .address("100 Industrial Way")
                .isActive(true)
                .build();
        customer.setId(1L);

        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .standardCost(new BigDecimal("12.50"))
                .isActive(true)
                .build();
        product.setId(2L);

        salesOrder = SalesOrder.builder()
                .orderNumber("SO-1001")
                .customer(customer)
                .totalAmount(new BigDecimal("12500.00"))
                .totalCost(new BigDecimal("6250.00"))
                .grossProfit(new BigDecimal("6250.00"))
                .profitMarginPercentage(new BigDecimal("50.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .orderDate(LocalDate.now())
                .expectedDeliveryDate(LocalDate.now().plusDays(7))
                .build();
        salesOrder.setId(10L);
        salesOrderLine = line(100L, product, "500.00", "25.00");
        salesOrderLine.setUnitCost(new BigDecimal("12.50"));
        salesOrderLine.setLineCost(new BigDecimal("6250.00"));
        salesOrder.addLine(salesOrderLine);

        salesOrderRequest = SalesOrderRequest.builder()
                .orderNumber("SO-1001")
                .customerId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitPrice(new BigDecimal("25.00"))
                .build();
    }

    private static SalesOrderLine line(Long id, Product product, String quantity, String unitPrice) {
        BigDecimal qty = new BigDecimal(quantity);
        BigDecimal price = new BigDecimal(unitPrice);
        SalesOrderLine line = SalesOrderLine.builder()
                .product(product)
                .orderedQuantity(qty)
                .unit(product.getUnitOfMeasure())
                .unitPrice(price)
                .lineAmount(qty.multiply(price))
                .build();
        line.setId(id);
        return line;
    }

    private static ProfitCalculationResponse projection(String unitCost, String totalCogs) {
        return ProfitCalculationResponse.builder()
                .blendedUnitCost(new BigDecimal(unitCost))
                .totalCogs(new BigDecimal(totalCogs))
                .build();
    }

    private static MaterialLot releasedLot(String lotNumber, Product product, String quantity, String unitCost) {
        return MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .quantity(new BigDecimal(quantity))
                .unitCost(unitCost != null ? new BigDecimal(unitCost) : null)
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.RELEASED)
                .build();
    }

    @Test
    @DisplayName("Should create sales order and calculate total amount and deal profit automatically")
    void createSalesOrder_success() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerService.getCustomerEntity(1L)).thenReturn(customer);
        when(productService.getProductEntity(2L)).thenReturn(product);
        when(profitCalculationService.computeProfit(any(Product.class), any(BigDecimal.class), any(BigDecimal.class)))
                .thenReturn(projection("12.50", "6250.00"));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        SalesOrderResponse response = salesOrderService.createSalesOrder(salesOrderRequest);

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
        assertThat(response.getCustomerCode()).isEqualTo("CUST-APEX");
        assertThat(response.getLineCount()).isEqualTo(1);
        assertThat(response.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getOrderedQuantity()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(response.getUnit()).isEqualTo(UnitOfMeasure.LITER);
        assertThat(response.getTotalAmount()).isEqualByComparingTo(new BigDecimal("12500.00"));
        assertThat(response.getUnitCost()).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(response.getTotalCost()).isEqualByComparingTo(new BigDecimal("6250.00"));
        assertThat(response.getGrossProfit()).isEqualByComparingTo(new BigDecimal("6250.00"));
        assertThat(response.getProfitMarginPercentage()).isEqualByComparingTo(new BigDecimal("50.00"));
        assertThat(response.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
        verify(salesOrderRepository).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("Should total a two-line order as the sum of its lines and leave the legacy single-line fields empty")
    void createSalesOrder_twoLines_headerTotalsAreSumOfLines() {
        Product naoh = Product.builder()
                .code("CHEM-NAOH-50")
                .name("Sodium Hydroxide 50%")
                .unitOfMeasure(UnitOfMeasure.KG)
                .isActive(true)
                .build();
        naoh.setId(3L);
        SalesOrderRequest request = SalesOrderRequest.builder()
                .orderNumber("SO-2002")
                .customerId(1L)
                .lines(List.of(
                        OrderLineRequest.builder().productId(2L)
                                .orderedQuantity(new BigDecimal("100")).unitPrice(new BigDecimal("20.00")).build(),
                        OrderLineRequest.builder().productId(3L)
                                .orderedQuantity(new BigDecimal("50")).unitPrice(new BigDecimal("40.00")).build()))
                .build();

        when(salesOrderRepository.existsByOrderNumber("SO-2002")).thenReturn(false);
        when(customerService.getCustomerEntity(1L)).thenReturn(customer);
        when(productService.getProductEntity(2L)).thenReturn(product);
        when(productService.getProductEntity(3L)).thenReturn(naoh);
        when(profitCalculationService.computeProfit(eq(product), any(BigDecimal.class), any(BigDecimal.class)))
                .thenReturn(projection("12.00", "1200.00"));
        when(profitCalculationService.computeProfit(eq(naoh), any(BigDecimal.class), any(BigDecimal.class)))
                .thenReturn(projection("30.00", "1500.00"));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        SalesOrderResponse response = salesOrderService.createSalesOrder(request);

        // Revenue 100 x 20 + 50 x 40 = 2000 + 2000; cost 1200 + 1500
        assertThat(response.getLineCount()).isEqualTo(2);
        assertThat(response.getLines()).extracting(SalesOrderResponse.Line::getLineNumber).containsExactly(1, 2);
        assertThat(response.getLines()).extracting(SalesOrderResponse.Line::getProductCode)
                .containsExactly("CHEM-HCL-37", "CHEM-NAOH-50");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("4000.00");
        assertThat(response.getTotalCost()).isEqualByComparingTo("2700.00");
        assertThat(response.getGrossProfit()).isEqualByComparingTo("1300.00");
        assertThat(response.getProfitMarginPercentage()).isEqualByComparingTo("32.50");
        assertThat(response.getProductCode()).isNull();
        assertThat(response.getOrderedQuantity()).isNull();
        assertThat(response.getUnit()).isNull();
        assertThat(response.getUnitPrice()).isNull();
        assertThat(response.getUnitCost()).isNull();
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when orderNumber already exists")
    void createSalesOrder_duplicateOrderNumber_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(true);

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("SO-1001");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when customer is not found")
    void createSalesOrder_customerNotFound_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerService.getCustomerEntity(1L))
                .thenThrow(new ResourceNotFoundException("Customer", "id", 1L));

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Customer");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when product is not found")
    void createSalesOrder_productNotFound_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerService.getCustomerEntity(1L)).thenReturn(customer);
        when(productService.getProductEntity(2L))
                .thenThrow(new ResourceNotFoundException("Product", "id", 2L));

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product");
    }

    @Test
    @DisplayName("Should find sales order by ID")
    void getSalesOrderById_success() {
        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));
        when(profitCalculationService.computeProfit(any(Product.class), any(BigDecimal.class), any(BigDecimal.class), any(FifoLots.class)))
                .thenReturn(projection("12.50", "6250.00"));

        SalesOrderResponse response = salesOrderService.getSalesOrderById(10L);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(10L);
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should find sales order by order number")
    void getSalesOrderByOrderNumber_success() {
        when(salesOrderRepository.findByOrderNumber("SO-1001")).thenReturn(Optional.of(salesOrder));
        when(profitCalculationService.computeProfit(any(Product.class), any(BigDecimal.class), any(BigDecimal.class), any(FifoLots.class)))
                .thenReturn(projection("12.50", "6250.00"));

        SalesOrderResponse response = salesOrderService.getSalesOrderByOrderNumber("SO-1001");

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should deliver sales order and deduct stock from released lots via FIFO")
    void deliverSalesOrder_success() {
        MaterialLot lot = releasedLot("LOT-HCL-01", product, "500.00", null);
        lot.setId(50L);

        List<MaterialLot> lockedLots = List.of(lot);
        List<LotAllocation> allocations = List.of(new LotAllocation(lot, new BigDecimal("500.00")));

        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(lockedLots);
        when(inventoryStockService.consumeFifo(lockedLots, new BigDecimal("500.00"), 100L, "SO-1001")).thenReturn(allocations);
        when(profitCalculationService.computeRealizedProfit(product, new BigDecimal("500.00"), new BigDecimal("12500.0000"), allocations))
                .thenAnswer(inv -> costingEngine.computeRealizedProfit(
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(salesOrder);

        SalesOrderResponse response = salesOrderService.deliverSalesOrder(10L);

        assertThat(response).isNotNull();
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
        // Stock is deducted FIFO from the locked released lots, for the order line, tagged with the order number
        verify(inventoryStockService).consumeFifo(lockedLots, new BigDecimal("500.00"), 100L, "SO-1001");
        verify(salesOrderRepository).save(salesOrder);
    }

    @Test
    @DisplayName("Should publish SalesOrderDeliveredEvent after dispatch so other modules can react")
    void deliverSalesOrder_publishesDeliveredEvent() {
        MaterialLot lot = releasedLot("LOT-HCL-01", product, "500.00", "10.00");
        List<LotAllocation> allocations = List.of(new LotAllocation(lot, new BigDecimal("500.00")));

        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(List.of(lot));
        when(inventoryStockService.consumeFifo(anyList(), any(BigDecimal.class), anyLong(), eq("SO-1001"))).thenReturn(allocations);
        when(profitCalculationService.computeRealizedProfit(any(), any(), any(), anyList()))
                .thenAnswer(inv -> costingEngine.computeRealizedProfit(
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(salesOrder);

        salesOrderService.deliverSalesOrder(10L);

        verify(eventPublisher).publishEvent(new SalesOrderDeliveredEvent(10L, "SO-1001"));
    }

    @Test
    @DisplayName("Should refuse dispatch with BusinessRuleViolationException when released stock is insufficient")
    void deliverSalesOrder_insufficientStock_throwsAndConsumesNothing() {
        MaterialLot lot = releasedLot("LOT-HCL-01", product, "100.00", null);

        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(List.of(lot));

        assertThatThrownBy(() -> salesOrderService.deliverSalesOrder(10L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Insufficient released stock");

        verify(inventoryStockService, never()).consumeFifo(anyList(), any(), any(), any());
        verify(salesOrderRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
        assertThat(lot.getQuantity()).isEqualByComparingTo("100.00");
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Should refuse dispatch of a two-line order when one line is short, consuming nothing for any line")
    void deliverSalesOrder_oneLineShort_consumesNothingForAnyLine() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(3L);
        SalesOrder order = SalesOrder.builder()
                .orderNumber("SO-2LINE")
                .customer(customer)
                .totalAmount(new BigDecimal("14500.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(40L);
        order.addLine(line(401L, product, "500.00", "25.00"));
        order.addLine(line(402L, naoh, "50.00", "40.00"));

        when(salesOrderRepository.findById(40L)).thenReturn(Optional.of(order));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(List.of(releasedLot("LOT-HCL-01", product, "500.00", null)));
        when(inventoryStockService.lockReleasedLotsFifo(3L)).thenReturn(List.of(releasedLot("LOT-NAOH-01", naoh, "10.00", null)));

        assertThatThrownBy(() -> salesOrderService.deliverSalesOrder(40L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Insufficient released stock")
                .hasMessageContaining("CHEM-NAOH-50");

        verify(inventoryStockService, never()).consumeFifo(anyList(), any(), any(), any());
        verify(profitCalculationService, never()).computeRealizedProfit(any(), any(), any(), anyList());
        verify(salesOrderRepository, never()).save(any());
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Should consume stock per line with each line's id and total the realized cost across lines")
    void deliverSalesOrder_twoLines_consumesPerLineId() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(3L);
        SalesOrder order = SalesOrder.builder()
                .orderNumber("SO-2LINE")
                .customer(customer)
                .totalAmount(new BigDecimal("14500.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(40L);
        order.addLine(line(401L, product, "500.00", "25.00"));
        order.addLine(line(402L, naoh, "50.00", "40.00"));
        MaterialLot hclLot = releasedLot("LOT-HCL-01", product, "500.00", "10.00");
        MaterialLot naohLot = releasedLot("LOT-NAOH-01", naoh, "50.00", "20.00");

        when(salesOrderRepository.findById(40L)).thenReturn(Optional.of(order));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(List.of(hclLot));
        when(inventoryStockService.lockReleasedLotsFifo(3L)).thenReturn(List.of(naohLot));
        when(inventoryStockService.consumeFifo(List.of(hclLot), new BigDecimal("500.00"), 401L, "SO-2LINE"))
                .thenReturn(List.of(new LotAllocation(hclLot, new BigDecimal("500.00"))));
        when(inventoryStockService.consumeFifo(List.of(naohLot), new BigDecimal("50.00"), 402L, "SO-2LINE"))
                .thenReturn(List.of(new LotAllocation(naohLot, new BigDecimal("50.00"))));
        when(profitCalculationService.computeRealizedProfit(any(), any(), any(), anyList()))
                .thenAnswer(inv -> costingEngine.computeRealizedProfit(
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(order);

        salesOrderService.deliverSalesOrder(40L);

        verify(inventoryStockService).consumeFifo(List.of(hclLot), new BigDecimal("500.00"), 401L, "SO-2LINE");
        verify(inventoryStockService).consumeFifo(List.of(naohLot), new BigDecimal("50.00"), 402L, "SO-2LINE");
        // Revenue 12500 + 2000 = 14500; cost 500 x 10 + 50 x 20 = 6000
        assertThat(order.getTotalAmount()).isEqualByComparingTo("14500.00");
        assertThat(order.getTotalCost()).isEqualByComparingTo("6000.00");
        assertThat(order.getGrossProfit()).isEqualByComparingTo("8500.00");
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }

    @Test
    @DisplayName("Should refuse to deliver an order that is already delivered")
    void deliverSalesOrder_alreadyDelivered_throws() {
        salesOrder.setStatus(SalesOrderStatus.DELIVERED);
        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));

        assertThatThrownBy(() -> salesOrderService.deliverSalesOrder(10L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already delivered");

        verify(inventoryStockService, never()).lockReleasedLotsFifo(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Should accurately calculate blended FIFO COGS and profit across multiple lots with different purchase costs")
    void deliverSalesOrder_blendedFifoCost_calculatesExactProfit() {
        // Lot 1: 500 L @ $10.00/L
        MaterialLot lot1 = releasedLot("LOT-HCL-01", product, "500.00", "10.00");
        // Lot 2: 100 L @ $11.00/L (replenishment for shortage)
        MaterialLot lot2 = releasedLot("LOT-HCL-02", product, "100.00", "11.00");

        // Sales order: 600 L @ $11.00/L -> Revenue $6600.00
        SalesOrder orderFor600L = SalesOrder.builder()
                .orderNumber("SO-600")
                .customer(customer)
                .totalAmount(new BigDecimal("6600.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        orderFor600L.setId(20L);
        orderFor600L.addLine(line(200L, product, "600.00", "11.00"));

        when(salesOrderRepository.findById(20L)).thenReturn(Optional.of(orderFor600L));
        when(inventoryStockService.lockReleasedLotsFifo(2L)).thenReturn(List.of(lot1, lot2));
        when(inventoryStockService.consumeFifo(List.of(lot1, lot2), new BigDecimal("600.00"), 200L, "SO-600"))
                .thenReturn(List.of(new LotAllocation(lot1, new BigDecimal("500.00")),
                        new LotAllocation(lot2, new BigDecimal("100.00"))));
        when(profitCalculationService.computeRealizedProfit(eq(product), any(), any(), anyList()))
                .thenAnswer(inv -> costingEngine.computeRealizedProfit(
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(orderFor600L);

        SalesOrderResponse response = salesOrderService.deliverSalesOrder(20L);

        assertThat(response).isNotNull();
        assertThat(orderFor600L.getTotalCost()).isEqualByComparingTo(new BigDecimal("6100.00"));

        assertThat(orderFor600L.getGrossProfit()).isEqualByComparingTo(new BigDecimal("500.00"));

        assertThat(orderFor600L.getProfitMarginPercentage()).isEqualByComparingTo(new BigDecimal("7.58"));
        assertThat(orderFor600L.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }

    @Test
    @DisplayName("Should accurately calculate profit when raw material and reactor production costs are combined")
    void deliverSalesOrder_rawMaterialPlusProductionCost_calculatesExactProfit() {
        Product chemical = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .rawMaterialCost(new BigDecimal("4.00"))
                .productionCost(new BigDecimal("4.00"))
                .standardCost(new BigDecimal("8.00"))
                .build();
        chemical.setId(5L);

        // Lot: 100 L bought for Rs 4.00 / L
        MaterialLot lot = releasedLot("LOT-HCL-100", chemical, "100.00", "4.00");
        lot.setId(100L);

        // Sales order: 100 L sold @ Rs 12.00 / L -> Total Revenue Rs 1200.00
        SalesOrder order = SalesOrder.builder()
                .orderNumber("SO-100-RS")
                .customer(customer)
                .totalAmount(new BigDecimal("1200.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .build();
        order.setId(30L);
        SalesOrderLine orderLine = line(300L, chemical, "100.00", "12.00");
        order.addLine(orderLine);

        when(salesOrderRepository.findById(30L)).thenReturn(Optional.of(order));
        when(inventoryStockService.lockReleasedLotsFifo(5L)).thenReturn(List.of(lot));
        when(inventoryStockService.consumeFifo(List.of(lot), new BigDecimal("100.00"), 300L, "SO-100-RS"))
                .thenReturn(List.of(new LotAllocation(lot, new BigDecimal("100.00"))));
        when(profitCalculationService.computeRealizedProfit(eq(chemical), any(), any(), anyList()))
                .thenAnswer(inv -> costingEngine.computeRealizedProfit(
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(order);

        SalesOrderResponse response = salesOrderService.deliverSalesOrder(30L);

        assertThat(response).isNotNull();
        // Material Cost (100 * Rs 4 = Rs 400) + Production Cost (100 * Rs 4 = Rs 400) = Rs 800.00
        assertThat(order.getTotalCost()).isEqualByComparingTo(new BigDecimal("800.00"));
        assertThat(orderLine.getUnitCost()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(response.getUnitCost()).isEqualByComparingTo(new BigDecimal("8.00"));
        // Gross Profit = Rs 1200 - Rs 800 = Rs 400.00 (Rs 4 / L profit)
        assertThat(order.getGrossProfit()).isEqualByComparingTo(new BigDecimal("400.00"));
        // Margin % = (400 / 1200) * 100 = 33.33%
        assertThat(order.getProfitMarginPercentage()).isEqualByComparingTo(new BigDecimal("33.33"));
        assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }
}
