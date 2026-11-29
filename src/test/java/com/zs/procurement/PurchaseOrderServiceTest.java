package com.zs.procurement;

import static org.mockito.Mockito.never;
import com.zs.common.exception.InvalidRequestException;
import static org.mockito.ArgumentMatchers.eq;
import com.zs.supplier.model.SupplierProduct;
import org.springframework.data.domain.Sort;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.service.SupplierService;
import com.zs.procurement.service.PurchaseOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private SupplierService supplierService;
    @Mock
    private ProductService productService;

    @InjectMocks
    private PurchaseOrderService purchaseOrderService;

    private Supplier supplier;
    private Product product;
    private PurchaseOrder purchaseOrder;
    private PurchaseOrderRequest poRequest;

    @BeforeEach
    void setUp() {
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
                .product(product)
                .orderedQuantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("12.00"))
                .totalAmount(new BigDecimal("9600.00"))
                .status(PurchaseOrderStatus.APPROVED)
                .orderDate(LocalDate.now())
                .expectedDeliveryDate(LocalDate.now().plusDays(7))
                .build();
        purchaseOrder.setId(20L);

        poRequest = PurchaseOrderRequest.builder()
                .poNumber("PO-2001")
                .supplierId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("800.00"))
                .unitPrice(new BigDecimal("12.00"))
                .build();
    }

    @Test
    @DisplayName("Should create approved purchase order with calculated totals")
    void createPurchaseOrder_success() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(false);
        SupplierProduct offer = SupplierProduct.builder().supplier(supplier).product(product)
                .unitPrice(new BigDecimal("8.00")).maxSupplyQuantity(new BigDecimal("100000")).build();
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class))).thenReturn(offer);
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenReturn(purchaseOrder);

        PurchaseOrderResponse response = purchaseOrderService.createPurchaseOrder(poRequest);

        assertThat(response).isNotNull();
        assertThat(response.getPoNumber()).isEqualTo("PO-2001");
        assertThat(response.getSupplierCode()).isEqualTo("SUPP-GLOBAL");
        assertThat(response.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getOrderedQuantity()).isEqualTo(new BigDecimal("800.00"));
        assertThat(response.getTotalAmount()).isEqualTo(new BigDecimal("9600.00"));
        assertThat(response.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);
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
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class)))
                .thenThrow(new ResourceNotFoundException("Supplier", "id", 1L));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(poRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Supplier");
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
    @DisplayName("Should mark purchase order RECEIVED and persist it")
    void markReceived_setsStatusAndSaves() {
        purchaseOrderService.markReceived(purchaseOrder);

        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        verify(purchaseOrderRepository).save(purchaseOrder);
    }

    @Test
    @DisplayName("Rejects a manual purchase order the supplier's catalog does not allow")
    void createPurchaseOrder_notInSupplierCatalog_throws() {
        when(purchaseOrderRepository.existsByPoNumber("PO-2001")).thenReturn(false);
        when(supplierService.requireOffer(eq(1L), eq(2L), any(BigDecimal.class)))
                .thenThrow(new InvalidRequestException("Supplier SUPP-1 does not supply CHEM-1."));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(poRequest))
                .isInstanceOf(InvalidRequestException.class);
        verify(purchaseOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Places an automatic purchase order at the supplier offer's price")
    void createFromOffer_usesOfferPrice() {
        SupplierProduct offer = SupplierProduct.builder().supplier(supplier).product(product)
                .unitPrice(new BigDecimal("8.00")).maxSupplyQuantity(new BigDecimal("900")).build();
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchaseOrder po = purchaseOrderService.createFromOffer(offer, new BigDecimal("900"), "PO-AUTO-1-1", "auto");

        assertThat(po.getPoNumber()).isEqualTo("PO-AUTO-1-1");
        assertThat(po.getUnitPrice()).isEqualByComparingTo("8.00");
        assertThat(po.getTotalAmount()).isEqualByComparingTo("7200");
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);
        assertThat(po.getSupplier()).isSameAs(supplier);
    }
}
