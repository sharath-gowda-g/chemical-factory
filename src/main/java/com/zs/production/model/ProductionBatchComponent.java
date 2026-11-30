package com.zs.production.model;

import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** A raw material a batch needs: the recipe quantity scaled to the batch, copied when planned. */
@Entity
@Table(name = "production_batch_components")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductionBatchComponent extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "production_batch_id", nullable = false)
    private ProductionBatch batch;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "component_product_id", nullable = false)
    private Product component;

    @Column(name = "required_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal requiredQuantity;

    @Builder.Default
    @Column(name = "issued_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal issuedQuantity = BigDecimal.ZERO;

    void attachTo(ProductionBatch batch, int number) {
        this.batch = batch;
        this.lineNumber = number;
    }

    void addIssued(BigDecimal quantity) {
        issuedQuantity = issuedQuantity.add(quantity);
    }
}
