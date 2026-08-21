package com.zs.quality.dto;

import com.zs.common.enums.InspectionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QualityInspectionResponse {

    private Long id;
    private String inspectionNumber;
    private Long materialLotId;
    private String lotNumber;
    private Long productId;
    private String productCode;
    private String productName;
    private LocalDate inspectionDate;
    private String inspector;
    private InspectionStatus status;
    private BigDecimal purityPercentage;
    private BigDecimal phValue;
    private String certificateOfAnalysisNumber;
    private String remarks;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
