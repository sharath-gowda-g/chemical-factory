package com.zs.quality;

import com.zs.common.enums.InspectionStatus;
import com.zs.common.response.ApiResponse;
import com.zs.quality.controller.QualityInspectionController;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.service.QualityInspectionService;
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
class QualityInspectionControllerTest {

    @Mock
    private QualityInspectionService qualityInspectionService;

    @InjectMocks
    private QualityInspectionController qualityInspectionController;

    private QualityInspectionResponse qcResponse;
    private QualityInspectionRequest qcRequest;

    @BeforeEach
    void setUp() {
        qcResponse = QualityInspectionResponse.builder()
                .id(1L)
                .inspectionNumber("QC-1001")
                .lotNumber("LOT-CHEM-HCL-37-PO-2001")
                .status(InspectionStatus.PASSED)
                .purityPercentage(new BigDecimal("99.40"))
                .certificateOfAnalysisNumber("COA-QC-1001")
                .build();

        qcRequest = QualityInspectionRequest.builder()
                .materialLotId(10L)
                .purityPercentage(new BigDecimal("99.40"))
                .status(InspectionStatus.PASSED)
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when recording QC assay and releasing lot")
    void createInspection_returns201() {
        when(qualityInspectionService.createInspection(qcRequest)).thenReturn(qcResponse);

        ResponseEntity<ApiResponse<QualityInspectionResponse>> response = qualityInspectionController.createInspection(qcRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getCertificateOfAnalysisNumber()).isEqualTo("COA-QC-1001");
    }

    @Test
    @DisplayName("Should return HTTP 200 when fetching QC record by ID")
    void getInspectionById_returns200() {
        when(qualityInspectionService.getInspectionById(1L)).thenReturn(qcResponse);

        ResponseEntity<ApiResponse<QualityInspectionResponse>> response = qualityInspectionController.getInspectionById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when listing all inspections")
    void getAllInspections_returns200() {
        when(qualityInspectionService.getAllInspections()).thenReturn(List.of(qcResponse));

        ResponseEntity<ApiResponse<List<QualityInspectionResponse>>> response = qualityInspectionController.getAllInspections();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
    }
}
