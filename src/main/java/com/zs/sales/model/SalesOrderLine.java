package com.zs.sales.model;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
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

import java.math.BigDecimal;

/**
 * One chemical on a sales order. Cost fields hold the projection while the order is open and the
 * realized (lot-based) cost once it is delivered.
 */
@Entity
@Table(name = "sales_order_lines")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesOrderLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false)
    private SalesOrder salesOrder;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "ordered_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal orderedQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit", nullable = false, length = 30)
    private UnitOfMeasure unit;

    @Column(name = "unit_price", precision = 15, scale = 4, nullable = false)
    private BigDecimal unitPrice;

    /** orderedQuantity x unitPrice. */
    @Column(name = "line_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal lineAmount;

    @Column(name = "unit_cost", precision = 15, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "line_cost", precision = 15, scale = 2)
    private BigDecimal lineCost;

    /** Links the line to its order with the next line number (called by {@link SalesOrder#addLine}). */
    void attachTo(SalesOrder order, int number) {
        this.salesOrder = order;
        this.lineNumber = number;
    }

    /** Records the line's cost: projected at order time, realized at dispatch. */
    public void recordCost(BigDecimal unitCost, BigDecimal lineCost) {
        this.unitCost = unitCost;
        this.lineCost = lineCost;
    }
}
