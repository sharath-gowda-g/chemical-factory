package com.zs.inventory;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.response.ApiResponse;
import com.zs.inventory.controller.InventoryController;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.service.InventoryService;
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
class InventoryControllerTest {

    @Mock
    private InventoryService inventoryService;

    @InjectMocks
    private InventoryController inventoryController;

    private MaterialLotResponse lotResponse;
    private ReceiveLotRequest receiveLotRequest;

    @BeforeEach
    void setUp() {
        lotResponse = MaterialLotResponse.builder()
                .id(1L)
                .lotNumber("LOT-CHEM-HCL-37-PO-2001")
                .productCode("CHEM-HCL-37")
                .quantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.QUARANTINE)
                .location("Quarantine Warehouse Zone")
                .build();

        receiveLotRequest = ReceiveLotRequest.builder()
                .purchaseOrderId(10L)
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when receiving lot into quarantine")
    void receiveLot_returns201() {
        when(inventoryService.receiveLot(receiveLotRequest)).thenReturn(lotResponse);

        ResponseEntity<ApiResponse<MaterialLotResponse>> response = inventoryController.receiveLot(receiveLotRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getStatus()).isEqualTo(LotStatus.QUARANTINE);
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting lot by ID")
    void getLotById_returns200() {
        when(inventoryService.getLotById(1L)).thenReturn(lotResponse);

        ResponseEntity<ApiResponse<MaterialLotResponse>> response = inventoryController.getLotById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when listing all lots")
    void getAllLots_returns200() {
        when(inventoryService.getAllLots()).thenReturn(List.of(lotResponse));

        ResponseEntity<ApiResponse<List<MaterialLotResponse>>> response = inventoryController.getAllLots();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
    }
}
