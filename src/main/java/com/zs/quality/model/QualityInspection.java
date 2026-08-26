package com.zs.quality.model;

import com.zs.common.enums.InspectionStatus;
import com.zs.common.model.BaseEntity;
import com.zs.inventory.model.MaterialLot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "quality_inspections")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class QualityInspection extends BaseEntity {

    @Column(name = "inspection_number", nullable = false, unique = true, length = 50)
    private String inspectionNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "material_lot_id", nullable = false)
    private MaterialLot materialLot;

    @Column(name = "inspection_date", nullable = false)
    private LocalDate inspectionDate;

    @Builder.Default
    @Column(name = "inspector", length = 100)
    private String inspector = "QC_ANALYST";

    @Enumerated(EnumType.STRING)//@Enumerated is used to map a Java enum
    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    private InspectionStatus status = InspectionStatus.PASSED;

    @Column(name = "purity_percentage", precision = 5, scale = 2)
    private BigDecimal purityPercentage;

    @Column(name = "ph_value", precision = 4, scale = 2)
    private BigDecimal phValue;

    @Column(name = "coa_number", length = 50)
    private String certificateOfAnalysisNumber;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
