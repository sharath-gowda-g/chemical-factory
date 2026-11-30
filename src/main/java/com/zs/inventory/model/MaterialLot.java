package com.zs.inventory.model;

import com.zs.common.enums.LotStatus;
import com.zs.common.exception.BusinessRuleViolationException;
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

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "material_lots")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MaterialLot extends BaseEntity {

    public static final String QUARANTINE_LOCATION = "Quarantine Warehouse Zone";
    public static final String RELEASED_LOCATION = "Main Chemical Warehouse Bay-1";
    public static final String REJECTED_LOCATION = "Hazmat Quarantine Rejection Vault";
    public static final String EXPIRED_LOCATION = "Expired Stock Hold (awaiting disposal)";
    public static final String DISPATCHED_LOCATION_PREFIX = "Dispatched / Consumed for ";

    @Column(name = "lot_number", nullable = false, unique = true, length = 60)
    private String lotNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** The purchase order line this lot was received against. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_order_line_id")
    private PurchaseOrderLine purchaseOrderLine;

    /** The production batch that made this lot (null for purchased lots). */
    @Column(name = "production_batch_id")
    private Long productionBatchId;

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
    private String location = QUARANTINE_LOCATION;

    @Column(name = "manufacturing_date")
    private LocalDate manufacturingDate;

    /** Shelf-life end: past it the lot is excluded from stock, release and dispatch. */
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

    // ------------------------------------------------------------------ lifecycle
    // A lot changes state only through these actions, each of which checks its own rule:
    // QUARANTINE -> RELEASED | REJECTED | EXPIRED,  RELEASED -> CONSUMED | EXPIRED.

    /** A new lot made by a production batch: starts in quarantine, awaiting QC like any received lot. */
    public static MaterialLot produce(String lotNumber, Product product, Long productionBatchId, BigDecimal quantity,
                                      BigDecimal unitCost, LocalDate manufacturingDate, LocalDate expiryDate) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("A produced lot must have a positive quantity.");
        }
        return MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .productionBatchId(productionBatchId)
                .quantity(quantity)
                .unitCost(unitCost)
                .unit(product.getUnitOfMeasure())
                .status(LotStatus.QUARANTINE)
                .location(QUARANTINE_LOCATION)
                .manufacturingDate(manufacturingDate)
                .expiryDate(expiryDate)
                .build();
    }

    /** A new lot received from a purchase order line: starts in quarantine, awaiting QC. */
    public static MaterialLot receive(String lotNumber, Product product, PurchaseOrderLine line, BigDecimal quantity,
                                      BigDecimal unitCost, UnitOfMeasure unit, LocalDate manufacturingDate, LocalDate expiryDate) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("A received lot must have a positive quantity.");
        }
        return MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .purchaseOrderLine(line)
                .quantity(quantity)
                .unitCost(unitCost)
                .unit(unit)
                .status(LotStatus.QUARANTINE)
                .location(QUARANTINE_LOCATION)
                .manufacturingDate(manufacturingDate)
                .expiryDate(expiryDate)
                .build();
    }

    /** QC passed: the lot becomes available for dispatch. Only an unexpired quarantined lot can be released. */
    public void release(LocalDate today) {
        requireStatus(LotStatus.QUARANTINE, "released");
        if (isExpiredOn(today)) {
            throw new BusinessRuleViolationException("Lot " + lotNumber + " expired on " + expiryDate + " and cannot be released.");
        }
        status = LotStatus.RELEASED;
        location = RELEASED_LOCATION;
    }

    /** QC failed: the lot is isolated and never used. */
    public void reject() {
        requireStatus(LotStatus.QUARANTINE, "rejected");
        status = LotStatus.REJECTED;
        location = REJECTED_LOCATION;
    }

    /**
     * Takes stock from a released lot for a customer order. When nothing is left the lot becomes
     * CONSUMED and is tagged with the order reference.
     *
     * @return the quantity actually taken (at most what the lot holds)
     */
    public BigDecimal consume(BigDecimal requested, String consumerReference) {
        requireStatus(LotStatus.RELEASED, "dispatched");
        if (requested == null || requested.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Quantity to take from lot " + lotNumber + " must be positive.");
        }
        BigDecimal taken = quantity.min(requested);
        quantity = quantity.subtract(taken);
        if (quantity.compareTo(BigDecimal.ZERO) == 0) {
            status = LotStatus.CONSUMED;
            location = DISPATCHED_LOCATION_PREFIX + consumerReference;
        }
        return taken;
    }

    /** Past its expiry date: blocked from dispatch and held for disposal. */
    public void expire(LocalDate today) {
        if (status != LotStatus.QUARANTINE && status != LotStatus.RELEASED) {
            throw new BusinessRuleViolationException("Lot " + lotNumber + " is " + status + " and cannot expire.");
        }
        if (!isExpiredOn(today)) {
            throw new BusinessRuleViolationException("Lot " + lotNumber + " has not reached its expiry date.");
        }
        status = LotStatus.EXPIRED;
        location = EXPIRED_LOCATION;
    }

    private void requireStatus(LotStatus required, String action) {
        if (status != required) {
            throw new BusinessRuleViolationException("Lot " + lotNumber + " is " + status + " and cannot be " + action + ".");
        }
    }
}
