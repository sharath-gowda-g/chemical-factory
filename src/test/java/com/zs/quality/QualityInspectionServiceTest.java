package com.zs.quality;

import org.springframework.data.domain.Sort;
import com.zs.common.enums.InspectionStatus;
import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.InventoryStockService;
import com.zs.product.model.Product;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.model.QualityInspection;
import com.zs.quality.repository.QualityInspectionRepository;
import com.zs.quality.service.QualityInspectionService;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QualityInspectionServiceTest {

    @Mock
    private QualityInspectionRepository qualityInspectionRepository;
    @Mock
    private InventoryStockService inventoryStockService;

    @InjectMocks
    private QualityInspectionService qualityInspectionService;

    private Product product;
    private MaterialLot materialLot;
    private QualityInspection qualityInspection;
    private QualityInspectionRequest qcRequest;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .safetyStockQuantity(new BigDecimal("100.00"))
                .unitOfMeasure(UnitOfMeasure.LITER)
                .build();
        product.setId(1L);

        materialLot = MaterialLot.builder()
                .lotNumber("LOT-CHEM-HCL-37-001")
                .product(product)
                .quantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.QUARANTINE)
                .location("Quarantine Warehouse Zone")
                .build();
        materialLot.setId(10L);

        qualityInspection = QualityInspection.builder()
                .inspectionNumber("QC-1001")
                .materialLot(materialLot)
                .status(InspectionStatus.PASSED)
                .purityPercentage(new BigDecimal("99.40"))
                .phValue(new BigDecimal("0.35"))
                .certificateOfAnalysisNumber("COA-QC-1001")
                .inspectionDate(LocalDate.now())
                .inspector("Dr. E. Vance")
                .build();
        qualityInspection.setId(100L);

        qcRequest = QualityInspectionRequest.builder()
                .inspectionNumber("QC-1001")
                .materialLotId(10L)
                .status(InspectionStatus.PASSED)
                .purityPercentage(new BigDecimal("99.40"))
                .phValue(new BigDecimal("0.35"))
                .inspector("Dr. E. Vance")
                .remarks("High purity batch approved.")
                .build();
    }

    @Test
    @DisplayName("Should pass inspection, release lot and generate COA without touching the product's safety stock")
    void createInspection_passed_releasesLotAndGeneratesCoa() {
        when(inventoryStockService.getLotForUpdate(10L)).thenReturn(materialLot);
        when(qualityInspectionRepository.existsByInspectionNumber("QC-1001")).thenReturn(false);
        when(qualityInspectionRepository.save(any(QualityInspection.class))).thenReturn(qualityInspection);

        QualityInspectionResponse response = qualityInspectionService.createInspection(qcRequest);

        assertThat(response).isNotNull();
        assertThat(response.getInspectionNumber()).isEqualTo("QC-1001");
        assertThat(response.getStatus()).isEqualTo(InspectionStatus.PASSED);
        assertThat(response.getCertificateOfAnalysisNumber()).isEqualTo("COA-QC-1001");
        assertThat(response.getPhValue()).isEqualTo(new BigDecimal("0.35"));
        assertThat(response.getInspector()).isEqualTo("Dr. E. Vance");
        // Lot is released by the inventory module (which records the movement against the inspection);
        // released stock is counted from lots, so the product's safety stock setting is left alone
        verify(inventoryStockService).releaseAfterQc(materialLot, "QC-1001");
        verify(inventoryStockService, never()).rejectAfterQc(any(), any());
        assertThat(product.getSafetyStockQuantity()).isEqualByComparingTo("100.00");
        verify(qualityInspectionRepository).save(any(QualityInspection.class));
    }

    @Test
    @DisplayName("Should fail inspection, mark lot REJECTED, and move to hazmat quarantine isolation")
    void createInspection_failed_rejectsLot() {
        qcRequest.setStatus(InspectionStatus.FAILED);
        qcRequest.setPurityPercentage(new BigDecimal("82.00")); // Impure

        QualityInspection failedInspection = QualityInspection.builder()
                .inspectionNumber("QC-1001")
                .materialLot(materialLot)
                .status(InspectionStatus.FAILED)
                .purityPercentage(new BigDecimal("82.00"))
                .certificateOfAnalysisNumber(null)
                .build();
        failedInspection.setId(100L);

        when(inventoryStockService.getLotForUpdate(10L)).thenReturn(materialLot);
        when(qualityInspectionRepository.existsByInspectionNumber("QC-1001")).thenReturn(false);
        when(qualityInspectionRepository.save(any(QualityInspection.class))).thenReturn(failedInspection);

        QualityInspectionResponse response = qualityInspectionService.createInspection(qcRequest);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(InspectionStatus.FAILED);
        assertThat(response.getCertificateOfAnalysisNumber()).isNull();
        verify(inventoryStockService).rejectAfterQc(materialLot, "QC-1001");
        verify(inventoryStockService, never()).releaseAfterQc(any(), any());
        assertThat(product.getSafetyStockQuantity()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when inspection number already exists")
    void createInspection_duplicateNumber_throwsException() {
        when(inventoryStockService.getLotForUpdate(10L)).thenReturn(materialLot);
        when(qualityInspectionRepository.existsByInspectionNumber("QC-1001")).thenReturn(true);

        assertThatThrownBy(() -> qualityInspectionService.createInspection(qcRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("QC-1001");
        verify(inventoryStockService, never()).releaseAfterQc(any(), any());
        verify(inventoryStockService, never()).rejectAfterQc(any(), any());
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when material lot does not exist")
    void createInspection_lotNotFound_throwsException() {
        when(inventoryStockService.getLotForUpdate(10L))
                .thenThrow(new ResourceNotFoundException("MaterialLot", "id", 10L));

        assertThatThrownBy(() -> qualityInspectionService.createInspection(qcRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("MaterialLot");
    }

    @Test
    @DisplayName("Should find inspection by ID")
    void getInspectionById_success() {
        when(qualityInspectionRepository.findById(100L)).thenReturn(Optional.of(qualityInspection));

        QualityInspectionResponse response = qualityInspectionService.getInspectionById(100L);

        assertThat(response).isNotNull();
        assertThat(response.getInspectionNumber()).isEqualTo("QC-1001");
    }

    @Test
    @DisplayName("Should list all quality inspections")
    void getAllInspections_success() {
        when(qualityInspectionRepository.findAll(any(Sort.class))).thenReturn(List.of(qualityInspection));

        List<QualityInspectionResponse> responses = qualityInspectionService.getAllInspections();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getInspectionNumber()).isEqualTo("QC-1001");
    }
}
