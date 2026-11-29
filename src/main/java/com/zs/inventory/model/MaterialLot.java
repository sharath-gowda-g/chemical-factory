package com.zs.inventory.model;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.model.BaseEntity;
import com.zs.procurement.model.PurchaseOrder;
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_id")
    private PurchaseOrder purchaseOrder;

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

    /**
     * Landed raw material cost per unit for this lot: the lot's own cost, else its purchase order
     * price, else the supplied fallback (normally {@link Product#fallbackRawMaterialCost()}).
     */
    public BigDecimal resolveRawMaterialUnitCost(BigDecimal fallback) {
        if (unitCost != null) {
            return unitCost;
        }
        if (purchaseOrder != null && purchaseOrder.getUnitPrice() != null) {
            return purchaseOrder.getUnitPrice();
        }
        return fallback;
    }
}
