package com.zs.quality.dto;

import com.zs.common.enums.InspectionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QualityInspectionResponse {

    private Long id;
    private String inspectionNumber;
    private String lotNumber;
    private InspectionStatus status;
    private BigDecimal purityPercentage;
    private BigDecimal phValue;
    private String inspector;
    private String certificateOfAnalysisNumber;
    private LocalDateTime createdAt;
}
