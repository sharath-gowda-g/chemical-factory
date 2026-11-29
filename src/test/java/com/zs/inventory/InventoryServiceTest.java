package com.zs.inventory;

import org.springframework.data.domain.Sort;
import com.zs.common.enums.LotStatus;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.model.StockMovement;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.inventory.service.InventoryService;
import com.zs.inventory.service.InventoryStockService;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.product.model.Product;
import com.zs.supplier.model.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private MaterialLotRepository materialLotRepository;
    @Mock
    private PurchaseOrderService purchaseOrderService;
    @Mock
    private InventoryStockService inventoryStockService;

    @InjectMocks
    private InventoryService inventoryService;

    private Product product;
    private Supplier supplier;
    private PurchaseOrder purchaseOrder;
    private PurchaseOrderLine poLine;
    private MaterialLot materialLot;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .build();
        product.setId(1L);

        supplier = Supplier.builder()
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .build();
        supplier.setId(2L);

        purchaseOrder = PurchaseOrder.builder()
                .poNumber("PO-2001")
                .supplier(supplier)
                .status(PurchaseOrderStatus.APPROVED)
                .build();
        purchaseOrder.setId(10L);
        poLine = PurchaseOrderLine.builder()
                .product(product)
                .orderedQuantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("12.00"))
                .lineAmount(new BigDecimal("9600.00"))
                .build();
        poLine.setId(11L);
        purchaseOrder.addLine(poLine);

        materialLot = MaterialLot.builder()
                .lotNumber("LOT-CHEM-HCL-37-PO-2001")
                .product(product)
                .purchaseOrderLine(poLine)
                .quantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.QUARANTINE) // Verified Quarantine Status
                .location("Quarantine Warehouse Zone")
                .build();
        materialLot.setId(50L);
    }

    private PurchaseOrderLine addSecondLine() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(3L);
        PurchaseOrderLine second = PurchaseOrderLine.builder()
                .product(naoh)
                .orderedQuantity(new BigDecimal("200.00"))
                .unit(UnitOfMeasure.KG)
                .unitPrice(new BigDecimal("30.00"))
                .lineAmount(new BigDecimal("6000.00"))
                .build();
        second.setId(12L);
        purchaseOrder.addLine(second);
        return second;
    }

    @Test
    @DisplayName("Should receive goods into QUARANTINE bay and record the line as received on the PO")
    void receiveLot_success_placesInQuarantine() {
        ReceiveLotRequest request = ReceiveLotRequest.builder()
                .purchaseOrderId(10L)
                .build();

        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);
        when(materialLotRepository.save(any(MaterialLot.class))).thenReturn(materialLot);

        MaterialLotResponse response = inventoryService.receiveLot(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(50L);
        assertThat(response.getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
        assertThat(response.getStatus()).isEqualTo(LotStatus.QUARANTINE);
        assertThat(response.getQuantity()).isEqualTo(new BigDecimal("800.00"));
        assertThat(response.getPoNumber()).isEqualTo("PO-2001");
        // The line is recorded as received through the procurement module (which marks the PO RECEIVED)
        verify(purchaseOrderService).recordLineReceived(purchaseOrder, poLine, new BigDecimal("800.00"));

        ArgumentCaptor<MaterialLot> saved = ArgumentCaptor.forClass(MaterialLot.class);
        verify(materialLotRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(LotStatus.QUARANTINE);
        assertThat(saved.getValue().getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
        assertThat(saved.getValue().getQuantity()).isEqualByComparingTo("800.00");
        assertThat(saved.getValue().getUnitCost()).isEqualByComparingTo("12.00");
        assertThat(saved.getValue().getPurchaseOrderLine()).isSameAs(poLine);
    }

    @Test
    @DisplayName("Should record a RECEIVED stock movement for the new lot")
    void receiveLot_success_recordsReceivedMovement() {
        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);
        when(materialLotRepository.save(any(MaterialLot.class))).thenReturn(materialLot);

        inventoryService.receiveLot(ReceiveLotRequest.builder().purchaseOrderId(10L).purchaseOrderLineId(11L).build());

        verify(inventoryStockService).recordMovement(eq(materialLot), eq(StockMovement.Type.RECEIVED),
                eq(new BigDecimal("800.00")), eq("PURCHASE_ORDER_LINE"), eq(11L), anyString());
    }

    @Test
    @DisplayName("Should require a line id when the purchase order has more than one line")
    void receiveLot_multiLineWithoutLineId_throwsInvalidRequest() {
        addSecondLine();
        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);

        assertThatThrownBy(() -> inventoryService.receiveLot(ReceiveLotRequest.builder().purchaseOrderId(10L).build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("purchaseOrderLineId");
        verify(materialLotRepository, never()).save(any());
        verify(purchaseOrderService, never()).recordLineReceived(any(), any(), any());
    }

    @Test
    @DisplayName("Should receive the named line of a multi-line purchase order")
    void receiveLot_multiLineWithLineId_receivesThatLine() {
        PurchaseOrderLine second = addSecondLine();
        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);
        when(materialLotRepository.save(any(MaterialLot.class))).thenAnswer(inv -> inv.getArgument(0));

        MaterialLotResponse response = inventoryService.receiveLot(
                ReceiveLotRequest.builder().purchaseOrderId(10L).purchaseOrderLineId(12L).build());

        assertThat(response.getProductCode()).isEqualTo("CHEM-NAOH-50");
        assertThat(response.getQuantity()).isEqualByComparingTo("200.00");
        verify(purchaseOrderService).recordLineReceived(purchaseOrder, second, new BigDecimal("200.00"));
    }

    @Test
    @DisplayName("Should refuse to receive a line that has already been received")
    void receiveLot_lineAlreadyReceived_throwsBusinessRuleViolation() {
        addSecondLine(); // keeps the order open after the first line is received
        purchaseOrder.receive(poLine, new BigDecimal("800.00"));
        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);

        assertThatThrownBy(() -> inventoryService.receiveLot(ReceiveLotRequest.builder()
                .purchaseOrderId(10L).purchaseOrderLineId(poLine.getId()).build()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already been received");
        verify(materialLotRepository, never()).save(any());
        verify(inventoryStockService, never()).recordMovement(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Should refuse to receive against a purchase order that is not APPROVED")
    void receiveLot_poNotApproved_throwsBusinessRuleViolation() {
        purchaseOrder.cancel("Supplier withdrew the offer");
        when(purchaseOrderService.getPurchaseOrderEntity(10L)).thenReturn(purchaseOrder);

        assertThatThrownBy(() -> inventoryService.receiveLot(ReceiveLotRequest.builder().purchaseOrderId(10L).build()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot be received");
        verify(materialLotRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when purchase order is invalid")
    void receiveLot_invalidPo_throwsException() {
        ReceiveLotRequest request = ReceiveLotRequest.builder().purchaseOrderId(99L).build();
        when(purchaseOrderService.getPurchaseOrderEntity(99L))
                .thenThrow(new ResourceNotFoundException("PurchaseOrder", "id", 99L));

        assertThatThrownBy(() -> inventoryService.receiveLot(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("PurchaseOrder");
        verify(materialLotRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should find chemical lot by ID")
    void getLotById_success() {
        when(materialLotRepository.findById(50L)).thenReturn(Optional.of(materialLot));

        MaterialLotResponse response = inventoryService.getLotById(50L);

        assertThat(response).isNotNull();
        assertThat(response.getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
        assertThat(response.getStatus()).isEqualTo(LotStatus.QUARANTINE);
    }

    @Test
    @DisplayName("Should list all chemical lots across warehouse")
    void getAllLots_success() {
        when(materialLotRepository.findAll(any(Sort.class))).thenReturn(List.of(materialLot));

        List<MaterialLotResponse> responses = inventoryService.getAllLots();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
    }
}
