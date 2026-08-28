package com.zs.inventory;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.inventory.service.InventoryService;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.product.model.Product;
import com.zs.supplier.model.Supplier;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private MaterialLotRepository materialLotRepository;
    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;

    @InjectMocks
    private InventoryService inventoryService;

    private Product product;
    private Supplier supplier;
    private PurchaseOrder purchaseOrder;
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
                .product(product)
                .orderedQuantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(PurchaseOrderStatus.APPROVED)
                .build();
        purchaseOrder.setId(10L);

        materialLot = MaterialLot.builder()
                .lotNumber("LOT-CHEM-HCL-37-PO-2001")
                .product(product)
                .purchaseOrder(purchaseOrder)
                .quantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.QUARANTINE) // Verified Quarantine Status
                .location("Quarantine Warehouse Zone")
                .build();
        materialLot.setId(50L);
    }

    @Test
    @DisplayName("Should receive goods into QUARANTINE bay and update PO status to RECEIVED")
    void receiveLot_success_placesInQuarantine() {
        ReceiveLotRequest request = ReceiveLotRequest.builder()
                .purchaseOrderId(10L)
                .build();

        when(purchaseOrderRepository.findById(10L)).thenReturn(Optional.of(purchaseOrder));
        when(materialLotRepository.save(any(MaterialLot.class))).thenReturn(materialLot);

        MaterialLotResponse response = inventoryService.receiveLot(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(50L);
        assertThat(response.getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
        assertThat(response.getStatus()).isEqualTo(LotStatus.QUARANTINE);
        assertThat(response.getQuantity()).isEqualTo(new BigDecimal("800.00"));
        assertThat(purchaseOrder.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        verify(purchaseOrderRepository).save(purchaseOrder);
        verify(materialLotRepository).save(any(MaterialLot.class));
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when purchase order is invalid")
    void receiveLot_invalidPo_throwsException() {
        ReceiveLotRequest request = ReceiveLotRequest.builder().purchaseOrderId(99L).build();
        when(purchaseOrderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.receiveLot(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("PurchaseOrder");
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
        when(materialLotRepository.findAll()).thenReturn(List.of(materialLot));

        List<MaterialLotResponse> responses = inventoryService.getAllLots();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getLotNumber()).isEqualTo("LOT-CHEM-HCL-37-PO-2001");
    }
}
