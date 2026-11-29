package com.zs.procurement;

import com.zs.common.dto.OrderLineRequest;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.event.PurchaseOrderEvent;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.procurement.service.SourcingPlanner;
import com.zs.product.model.Product;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.springframework.context.ApplicationEventPublisher;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private SupplierService supplierService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);
    private static final Clock CLOCK = Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private PurchaseOrderService purchaseOrderService;

    private Supplier supplier;
    private Product product;
    private PurchaseOrder purchaseOrder;
    private PurchaseOrderRequest poRequest;

    @BeforeEach
    void setUp() {
        purchaseOrderService = new PurchaseOrderService(purchaseOrderRepository, supplierService, eventPublisher, CLOCK);
        supplier = Supplier.builder()
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .build();
        supplier.setId(1L);

        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .build();
        product.setId(2L);

        purchaseOrder = PurchaseOrder.builder()
                .poNumber("PO-2001")
                .supplier(supplier)
                .totalAmount(new BigDecimal("9600.00"))
                .status(PurchaseOrderStatus.SENT)
                .orderDate(LocalDate.now())
                .expectedDeliveryDate(LocalDate.now().plusDays(7))
                .build();
        purchaseOrder.setId(20L);
        purchaseOrder.addLine(poLine(product, "800.00", "12.00"));

        poRequest = PurchaseOrderRequest.builder()
                .poNumber("PO-2001")
                .supplierId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("800.00"))
                .unitPrice(new BigDecimal("12.00"))
                .build();
    }

    private static PurchaseOrderLine poLine(Product product, String quantity, String unitPrice) {
        BigDecimal qty = new BigDecimal(quantity);
        BigDecimal price = new BigDecimal(unitPrice);
        return PurchaseOrderLine.builder()
                .product(product)
                .orderedQuantity(qty)
                .unit(product.getUnitOfMeasure())
                .unitPrice(price)
                .lineAmount(qty.multiply(price))
                .build();
    }

    private SupplierProduct offer(Product product, String unitPrice, String maxSupply) {
        return SupplierProduct.builder().supplier(supplier).product(product)
                .unitPrice(new BigDecimal(unitPrice)).maxSupplyQuantity(new BigDecimal(maxSupply)).build();
    }

    @Test
    @DisplayName("Should create approved purchase order with calculated totals")
    void createPurchaseOrder_success() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(false);
        when(supplierService.getSupplierEntity(1L)).thenReturn(supplier);
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class))).thenReturn(offer(product, "8.00", "100000"));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchaseOrderResponse response = purchaseOrderService.createPurchaseOrder(poRequest);

        assertThat(response).isNotNull();
        assertThat(response.getPoNumber()).isEqualTo("PO-2001");
        assertThat(response.getSupplierCode()).isEqualTo("SUPP-GLOBAL");
        assertThat(response.getLineCount()).isEqualTo(1);
        assertThat(response.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getOrderedQuantity()).isEqualByComparingTo(new BigDecimal("800.00"));
        assertThat(response.getTotalAmount()).isEqualByComparingTo(new BigDecimal("9600.00"));
        assertThat(response.getStatus()).isEqualTo(PurchaseOrderStatus.SENT);
        verify(purchaseOrderRepository).save(any(PurchaseOrder.class));
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when poNumber already exists")
    void createPurchaseOrder_duplicatePoNumber_throwsException() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(true);

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(poRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("PO-2001");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when supplier does not exist")
    void createPurchaseOrder_supplierNotFound_throwsException() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(false);
        when(supplierService.getSupplierEntity(1L))
                .thenThrow(new ResourceNotFoundException("Supplier", "id", 1L));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(poRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Supplier");
        verify(purchaseOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should find purchase order by ID")
    void getPurchaseOrderById_success() {
        when(purchaseOrderRepository.findById(20L)).thenReturn(Optional.of(purchaseOrder));

        PurchaseOrderResponse response = purchaseOrderService.getPurchaseOrderById(20L);

        assertThat(response).isNotNull();
        assertThat(response.getPoNumber()).isEqualTo("PO-2001");
    }

    @Test
    @DisplayName("Should find purchase order by PO number")
    void getPurchaseOrderByPoNumber_success() {
        when(purchaseOrderRepository.findByPoNumber("PO-2001")).thenReturn(Optional.of(purchaseOrder));

        PurchaseOrderResponse response = purchaseOrderService.getPurchaseOrderByPoNumber("PO-2001");

        assertThat(response).isNotNull();
        assertThat(response.getPoNumber()).isEqualTo("PO-2001");
    }

    @Test
    @DisplayName("Should list all purchase orders")
    void getAllPurchaseOrders_success() {
        when(purchaseOrderRepository.findAll(any(Sort.class))).thenReturn(List.of(purchaseOrder));

        List<PurchaseOrderResponse> responses = purchaseOrderService.getAllPurchaseOrders();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getPoNumber()).isEqualTo("PO-2001");
    }

    @Test
    @DisplayName("Should mark a single-line purchase order RECEIVED once its line is received, and persist it")
    void recordLineReceived_singleLine_setsStatusAndSaves() {
        PurchaseOrderLine line = purchaseOrder.getLines().get(0);
        accept(purchaseOrder);

        purchaseOrderService.recordLineReceived(purchaseOrder, line, new BigDecimal("800.00"));

        assertThat(line.getReceivedQuantity()).isEqualByComparingTo("800.00");
        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        verify(purchaseOrderRepository).save(purchaseOrder);
    }

    @Test
    @DisplayName("Should keep a two-line purchase order PARTIALLY_RECEIVED until its last line is received")
    void recordLineReceived_twoLines_receivedOnlyAfterLastLine() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(3L);
        PurchaseOrderLine second = poLine(naoh, "200.00", "30.00");
        purchaseOrder.addLine(second);
        accept(purchaseOrder);
        PurchaseOrderLine first = purchaseOrder.getLines().get(0);

        purchaseOrderService.recordLineReceived(purchaseOrder, first, new BigDecimal("800.00"));
        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.PARTIALLY_RECEIVED);

        purchaseOrderService.recordLineReceived(purchaseOrder, second, new BigDecimal("200.00"));
        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
    }

    @Test
    @DisplayName("Rejects a manual purchase order the supplier's catalog does not allow")
    void createPurchaseOrder_notInSupplierCatalog_throws() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(false);
        when(supplierService.getSupplierEntity(1L)).thenReturn(supplier);
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class)))
                .thenThrow(new InvalidRequestException("Supplier SUPP-1 does not supply CHEM-1."));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(poRequest))
                .isInstanceOf(InvalidRequestException.class);
        verify(purchaseOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rejects a two-line purchase order when the supplier does not supply one of the chemicals")
    void createPurchaseOrder_twoLines_oneNotSupplied_throws() {
        PurchaseOrderRequest request = PurchaseOrderRequest.builder()
                .poNumber("PO-2002")
                .supplierId(1L)
                .lines(List.of(
                        OrderLineRequest.builder().productId(2L)
                                .orderedQuantity(new BigDecimal("100")).unitPrice(new BigDecimal("8.00")).build(),
                        OrderLineRequest.builder().productId(3L)
                                .orderedQuantity(new BigDecimal("50")).unitPrice(new BigDecimal("30.00")).build()))
                .build();
        when(purchaseOrderRepository.existsByPoNumber("PO-2002")).thenReturn(false);
        when(supplierService.getSupplierEntity(1L)).thenReturn(supplier);
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class))).thenReturn(offer(product, "8.00", "1000"));
        when(supplierService.requireOffer(eq(1L), eq(3L), any(BigDecimal.class)))
                .thenThrow(new InvalidRequestException("Supplier SUPP-GLOBAL does not supply CHEM-NAOH-50."));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("does not supply");
        verify(purchaseOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Refuses to cancel a purchase order that has a received line")
    void cancelPurchaseOrder_withReceivedLine_throws() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(3L);
        PurchaseOrderLine received = poLine(naoh, "200.00", "30.00");
        purchaseOrder.addLine(received);
        accept(purchaseOrder);
        purchaseOrder.receive(received, new BigDecimal("200.00"));
        when(purchaseOrderRepository.findById(20L)).thenReturn(Optional.of(purchaseOrder));

        assertThatThrownBy(() -> purchaseOrderService.cancelPurchaseOrder(20L, "No longer needed"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("PARTIALLY_RECEIVED");
        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.PARTIALLY_RECEIVED);
        verify(purchaseOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Places an automatic purchase order at the supplier offer's price")
    void createFromOffers_usesOfferPrice() {
        SupplierProduct offer = offer(product, "8.00", "900");
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchaseOrder po = purchaseOrderService.createFromOffers(supplier,
                List.of(new SourcingPlanner.Allocation(offer, new BigDecimal("900"))), "PO-AUTO-1-1", "auto", 1L);

        assertThat(po.getPoNumber()).isEqualTo("PO-AUTO-1-1");
        assertThat(po.getLines()).hasSize(1);
        assertThat(po.getLines().get(0).getUnitPrice()).isEqualByComparingTo("8.00");
        assertThat(po.getLines().get(0).getProduct()).isSameAs(product);
        assertThat(po.getTotalAmount()).isEqualByComparingTo("7200");
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.SENT);
        assertThat(po.getSourceSalesOrderId()).isEqualTo(1L);
        assertThat(po.getSupplier()).isSameAs(supplier);
        verify(eventPublisher).publishEvent(new PurchaseOrderEvent(po.getId(), PurchaseOrderEvent.Type.PLACED));
    }

    // ------------------------------------------------------------------ supplier answers

    @Test
    @DisplayName("Supplier accepts its own order with a delivery date; the purchasing team is notified")
    void acceptBySupplier_setsDateAndPublishes() {
        when(purchaseOrderRepository.findByIdAndSupplierId(20L, 1L)).thenReturn(Optional.of(purchaseOrder));
        when(purchaseOrderRepository.save(purchaseOrder)).thenReturn(purchaseOrder);

        PurchaseOrderResponse response = purchaseOrderService.acceptBySupplier(20L, 1L, TODAY.plusDays(4), "Drums of 200 L");

        assertThat(response.getStatus()).isEqualTo(PurchaseOrderStatus.ACCEPTED);
        assertThat(response.getExpectedDeliveryDate()).isEqualTo(TODAY.plusDays(4));
        assertThat(response.getSupplierNote()).isEqualTo("Drums of 200 L");
        assertThat(response.getAcceptedAt()).isEqualTo(TODAY.atStartOfDay());
        verify(eventPublisher).publishEvent(new PurchaseOrderEvent(20L, PurchaseOrderEvent.Type.ACCEPTED));
    }

    @Test
    @DisplayName("A supplier cannot answer another supplier's order (reported as not found)")
    void acceptBySupplier_otherSuppliersOrder_notFound() {
        when(purchaseOrderRepository.findByIdAndSupplierId(20L, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> purchaseOrderService.acceptBySupplier(20L, 99L, TODAY, null))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Supplier rejects with a reason; ships only after accepting")
    void rejectAndShip() {
        when(purchaseOrderRepository.findByIdAndSupplierId(20L, 1L)).thenReturn(Optional.of(purchaseOrder));

        assertThatThrownBy(() -> purchaseOrderService.markShippedBySupplier(20L, 1L, "KA-01-1234", null))
                .hasMessageContaining("only a ACCEPTED order can be marked as shipped");

        when(purchaseOrderRepository.save(purchaseOrder)).thenReturn(purchaseOrder);
        PurchaseOrderResponse rejected = purchaseOrderService.rejectBySupplier(20L, 1L, "Plant shutdown this month");
        assertThat(rejected.getStatus()).isEqualTo(PurchaseOrderStatus.REJECTED);
        assertThat(rejected.getRejectionReason()).isEqualTo("Plant shutdown this month");
        verify(eventPublisher).publishEvent(new PurchaseOrderEvent(20L, PurchaseOrderEvent.Type.REJECTED));
    }

    @Test
    @DisplayName("Open orders in every state still awaiting goods count as 'on order'")
    void openOrderedQuantity_countsAllOpenStatuses() {
        when(purchaseOrderRepository.sumOutstandingQuantity(2L, PurchaseOrderStatus.OPEN)).thenReturn(new BigDecimal("300"));

        assertThat(purchaseOrderService.getOpenOrderedQuantity(2L)).isEqualByComparingTo("300");
        assertThat(PurchaseOrderStatus.OPEN).containsExactlyInAnyOrder(PurchaseOrderStatus.SENT,
                PurchaseOrderStatus.ACCEPTED, PurchaseOrderStatus.SHIPPED, PurchaseOrderStatus.PARTIALLY_RECEIVED);
    }

    @Test
    @DisplayName("Automatic order numbers continue after the ones a sales order already has")
    void nextAutoPoNumber_skipsUsedNumbers() {
        when(purchaseOrderRepository.existsByPoNumber("PO-AUTO-7-1")).thenReturn(true);
        when(purchaseOrderRepository.existsByPoNumber("PO-AUTO-7-2")).thenReturn(true);
        when(purchaseOrderRepository.existsByPoNumber("PO-AUTO-7-3")).thenReturn(false);

        assertThat(purchaseOrderService.nextAutoPoNumber(7L)).isEqualTo("PO-AUTO-7-3");
    }

    private static void accept(PurchaseOrder po) {
        po.accept(TODAY.plusDays(3), null, TODAY, TODAY.atStartOfDay());
    }
}
