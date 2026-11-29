package com.zs.procurement.model;

import com.zs.common.exception.BusinessRuleViolationException;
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
 * One chemical on a purchase order, at the price agreed with the supplier. Receiving books the
 * line into one quarantine lot.
 */
@Entity
@Table(name = "purchase_order_lines")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchaseOrderLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "ordered_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal orderedQuantity;

    @Builder.Default
    @Column(name = "received_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit", nullable = false, length = 30)
    private UnitOfMeasure unit;

    @Column(name = "unit_price", precision = 15, scale = 4, nullable = false)
    private BigDecimal unitPrice;

    /** orderedQuantity x unitPrice. */
    @Column(name = "line_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal lineAmount;

    public boolean isFullyReceived() {
        return receivedQuantity.compareTo(orderedQuantity) >= 0;
    }

    /** Quantity still to be delivered. */
    public BigDecimal outstandingQuantity() {
        return orderedQuantity.subtract(receivedQuantity).max(BigDecimal.ZERO);
    }

    /** Links the line to its order with the next line number (called by {@link PurchaseOrder#addLine}). */
    void attachTo(PurchaseOrder order, int number) {
        this.purchaseOrder = order;
        this.lineNumber = number;
    }

    /** Records goods received; never more than is still outstanding (called by {@link PurchaseOrder#receive}). */
    void receive(BigDecimal quantity) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Received quantity must be positive.");
        }
        if (quantity.compareTo(outstandingQuantity()) > 0) {
            throw new BusinessRuleViolationException("Cannot receive " + quantity.stripTrailingZeros().toPlainString()
                    + " on line " + lineNumber + ": only " + outstandingQuantity().stripTrailingZeros().toPlainString()
                    + " is outstanding.");
        }
        receivedQuantity = receivedQuantity.add(quantity);
    }
}
