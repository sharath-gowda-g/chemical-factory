package com.zs.procurement.dto;

import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.UnitOfMeasure;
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
public class MaterialRequirementResponse {

    private Long id;
    private String requirementNumber;
    private Long salesOrderId;
    private String salesOrderNumber;
    private String productCode;
    private BigDecimal requiredQuantity;
    private BigDecimal currentStockQuantity;
    private BigDecimal shortageQuantity;
    private UnitOfMeasure unit;
    private RequirementStatus status;
    private LocalDateTime createdAt;
}
