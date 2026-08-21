package com.zs.quality.dto;

import com.zs.common.enums.InspectionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QualityInspectionRequest {

    @NotBlank(message = "Inspection number is required")
    private String inspectionNumber;

    @NotNull(message = "Material lot ID is required")
    private Long materialLotId;

    @Builder.Default
    private InspectionStatus status = InspectionStatus.PASSED;

    private BigDecimal purityPercentage;
    private BigDecimal phValue;
    private String inspector;
    private String remarks;
}
