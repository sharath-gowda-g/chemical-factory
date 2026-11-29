package com.zs.inventory.model;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.model.BaseEntity;
import com.zs.procurement.model.PurchaseOrderLine;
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
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "material_lots")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MaterialLot extends BaseEntity {

    @Column(name = "lot_number", nullable = false, unique = true, length = 60)
    private String lotNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** The purchase order line this lot was received against. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_line_id")
    private PurchaseOrderLine purchaseOrderLine;

    @Column(name = "quantity", nullable = false, precision = 15, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_cost", precision = 15, scale = 4)
    private BigDecimal unitCost;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit", nullable = false, length = 30)
    private UnitOfMeasure unit;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    private LotStatus status = LotStatus.QUARANTINE;

    @Builder.Default
    @Column(name = "location", length = 100)
    private String location = "Quarantine Warehouse Zone";

    @Column(name = "manufacturing_date")
    private LocalDate manufacturingDate;

    /** Shelf-life end; recorded now, enforced by a future shelf-life control. */
    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    /** True when the lot has an expiry date that is before {@code today}. */
    public boolean isExpiredOn(LocalDate today) {
        return expiryDate != null && expiryDate.isBefore(today);
    }

    /**
     * Landed raw material cost per unit for this lot: the lot's own cost, else its purchase order
     * line price, else the supplied fallback (normally {@link Product#fallbackRawMaterialCost()}).
     */
    public BigDecimal resolveRawMaterialUnitCost(BigDecimal fallback) {
        if (unitCost != null) {
            return unitCost;
        }
        if (purchaseOrderLine != null && purchaseOrderLine.getUnitPrice() != null) {
            return purchaseOrderLine.getUnitPrice();
        }
        return fallback;
    }
}
