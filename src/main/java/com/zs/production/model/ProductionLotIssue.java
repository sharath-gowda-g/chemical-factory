package com.zs.production.model;

import com.zs.common.model.BaseEntity;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Raw material taken from one lot for a batch (traceability: which lots went into which batch). */
@Entity
@Table(name = "production_lot_issues")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductionLotIssue extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "production_batch_id", nullable = false)
    private ProductionBatch batch;

    @Column(name = "material_lot_id", nullable = false)
    private Long materialLotId;

    @Column(name = "quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_cost", precision = 15, scale = 4, nullable = false)
    private BigDecimal unitCost;

    void attachTo(ProductionBatch batch) {
        this.batch = batch;
    }
}
