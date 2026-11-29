package com.zs.notification;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.notification.service.MailService;
import com.zs.notification.service.PurchaseOrderEmailNotifier;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.event.PurchaseOrderEvent;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderEmailNotifierTest {

    @Mock private PurchaseOrderService purchaseOrderService;
    @Mock private SupplierService supplierService;
    @Mock private MailService mailService;
    @InjectMocks private PurchaseOrderEmailNotifier notifier;

    private PurchaseOrderResponse po;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(notifier, "baseUrl", "https://factory.example");
        ReflectionTestUtils.setField(notifier, "purchasingEmail", "");
        po = PurchaseOrderResponse.builder()
                .id(5L).poNumber("PO-AUTO-9-1").supplierId(3L).supplierCode("SUP-A").supplierName("Alpha <Acids>")
                .status(PurchaseOrderStatus.SENT).expectedDeliveryDate(LocalDate.of(2026, 6, 8))
                .totalAmount(new BigDecimal("2400.00"))
                .lines(List.of(PurchaseOrderResponse.Line.builder().lineNumber(1).productCode("HCL").productName("Hydrochloric Acid")
                        .orderedQuantity(new BigDecimal("300.0000")).unit(UnitOfMeasure.LITER)
                        .unitPrice(new BigDecimal("8.0000")).lineAmount(new BigDecimal("2400.00")).build()))
                .build();
        when(purchaseOrderService.getPurchaseOrderById(5L)).thenReturn(po);
    }

    @Test
    @DisplayName("A new order is emailed to the supplier with its lines and a portal link (HTML-escaped)")
    void placed_emailsSupplier() {
        when(supplierService.getSupplierById(3L)).thenReturn(SupplierResponse.builder().email("orders@alpha.test").build());

        notifier.onPurchaseOrderEvent(new PurchaseOrderEvent(5L, PurchaseOrderEvent.Type.PLACED));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(mailService).send(eq("orders@alpha.test"), eq("New purchase order PO-AUTO-9-1"), text.capture(), html.capture());
        assertThat(text.getValue()).contains("HCL Hydrochloric Acid — 300 LITER @ ₹8 = ₹2400")
                .contains("https://factory.example/supplier-portal.html");
        assertThat(html.getValue()).contains("Alpha &lt;Acids&gt;").doesNotContain("Alpha <Acids>");
    }

    @Test
    @DisplayName("No email when the supplier has no address")
    void placed_supplierWithoutEmail_skipped() {
        when(supplierService.getSupplierById(3L)).thenReturn(SupplierResponse.builder().email(" ").build());

        notifier.onPurchaseOrderEvent(new PurchaseOrderEvent(5L, PurchaseOrderEvent.Type.PLACED));

        verify(mailService, never()).send(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("A rejection and its re-ordering are emailed to the purchasing team")
    void resourced_emailsPurchasing() {
        ReflectionTestUtils.setField(notifier, "purchasingEmail", "purchasing@factory.test");

        notifier.onPurchaseOrderEvent(new PurchaseOrderEvent(5L, PurchaseOrderEvent.Type.RESOURCED,
                "PO-AUTO-9-1 was rejected by SUP-A (maintenance). Purchase orders placed: PO-AUTO-9-2 → SUP-B 300 LITER @ ₹9."));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailService).send(eq("purchasing@factory.test"), eq("PO-AUTO-9-1 rejected by SUP-A"), text.capture(), anyString());
        assertThat(text.getValue()).contains("PO-AUTO-9-2 → SUP-B");
    }
}
