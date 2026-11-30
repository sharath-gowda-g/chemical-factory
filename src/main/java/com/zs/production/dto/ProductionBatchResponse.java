package com.zs.production.dto;

import com.zs.common.enums.ProductionBatchStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductionBatchResponse {

    private Long id;
    private String batchNumber;
    private Long productId;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private ProductionBatchStatus status;
    private BigDecimal plannedQuantity;
    private BigDecimal actualQuantity;
    private LocalDate plannedDate;
    private Long sourceSalesOrderId;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private BigDecimal materialCost;
    private BigDecimal conversionCost;
    private BigDecimal unitCost;
    private BigDecimal yieldPercent;
    private BigDecimal wasteQuantity;
    private Long outputLotId;
    private String outputLotNumber;
    private String notes;
    private String cancellationReason;
    /** For PLANNED batches: true when released stock covers every raw material right now. */
    private Boolean materialsAvailable;
    private LocalDateTime createdAt;
    private List<Component> components;
    /** The raw material lots issued to the batch (traceability). */
    private List<Issue> issues;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Component {
        private Integer lineNumber;
        private Long productId;
        private String productCode;
        private String productName;
        private UnitOfMeasure unit;
        private BigDecimal requiredQuantity;
        private BigDecimal issuedQuantity;
        /** Released stock right now (PLANNED batches only). */
        private BigDecimal availableQuantity;
        /** Required minus available, if positive (PLANNED batches only). */
        private BigDecimal shortQuantity;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Issue {
        private Long lotId;
        private String lotNumber;
        private String productCode;
        private BigDecimal quantity;
        private BigDecimal unitCost;
    }
}
