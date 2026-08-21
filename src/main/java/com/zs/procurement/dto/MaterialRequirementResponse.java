package com.zs.procurement.dto;

import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.UnitOfMeasure;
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
public class MaterialRequirementResponse {

    private Long id;
    private String requirementNumber;
    private Long salesOrderId;
    private String salesOrderNumber;
    private Long productId;
    private String productCode;
    private String productName;
    private BigDecimal requiredQuantity;
    private BigDecimal currentStockQuantity;
    private BigDecimal reservedQuantity;
    private BigDecimal shortageQuantity;
    private UnitOfMeasure unit;
    private LocalDate requiredByDate;
    private RequirementStatus status;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
