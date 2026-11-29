package com.zs.procurement.model;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.model.BaseEntity;
import com.zs.supplier.model.Supplier;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "purchase_orders")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchaseOrder extends BaseEntity {

    @Column(name = "po_number", nullable = false, unique = true, length = 50)
    private String poNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(name = "total_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal totalAmount;

    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    private PurchaseOrderStatus status = PurchaseOrderStatus.SENT;

    @Builder.Default
    @Column(name = "currency", length = 10)
    private String currency = "INR";

    @Column(name = "notes", length = 500)
    private String notes;

    /** Why the order was cancelled (set only when status is CANCELLED). */
    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** Sales order whose shortage this automatic order covers; null for manual orders. */
    @Column(name = "source_sales_order_id")
    private Long sourceSalesOrderId;

    /** The supplier's note when accepting or shipping (e.g. batch or packing details). */
    @Column(name = "supplier_note", length = 500)
    private String supplierNote;

    /** Why the supplier declined (set only when status is REJECTED). */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "shipped_at")
    private LocalDateTime shippedAt;

    /** Vehicle, consignment or tracking number given by the supplier on dispatch. */
    @Column(name = "shipment_reference", length = 200)
    private String shipmentReference;

    /** The chemicals on this purchase order, in line order. */
    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    public void addLine(PurchaseOrderLine line) {
        if (status != PurchaseOrderStatus.SENT) {
            throw new BusinessRuleViolationException("Lines can only be added before the supplier has answered the order.");
        }
        boolean duplicate = lines.stream().anyMatch(l -> l.getProduct().getId() != null
                && l.getProduct().getId().equals(line.getProduct().getId()));
        if (duplicate) {
            throw new BusinessRuleViolationException("Each chemical may appear only once per purchase order.");
        }
        line.attachTo(this, lines.size() + 1);
        lines.add(line);
        recalculateTotal();
    }

    // ------------------------------------------------------------------ supplier's answer

    /**
     * The supplier confirms the order and commits to a delivery date.
     *
     * @param deliveryDate the date the supplier promises (today or later)
     */
    public void accept(LocalDate deliveryDate, String note, LocalDate today, LocalDateTime now) {
        requireStatus(PurchaseOrderStatus.SENT, "accepted");
        if (deliveryDate == null || deliveryDate.isBefore(today)) {
            throw new BusinessRuleViolationException("A delivery date of today or later is required to accept " + poNumber + ".");
        }
        status = PurchaseOrderStatus.ACCEPTED;
        expectedDeliveryDate = deliveryDate;
        supplierNote = blankToNull(note);
        acceptedAt = now;
    }

    /** The supplier declines the order, with a reason. */
    public void reject(String reason, LocalDateTime now) {
        requireStatus(PurchaseOrderStatus.SENT, "rejected");
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A reason is required to reject " + poNumber + ".");
        }
        status = PurchaseOrderStatus.REJECTED;
        rejectionReason = reason.trim();
        rejectedAt = now;
    }

    /** The supplier has dispatched the goods. */
    public void markShipped(String reference, String note, LocalDateTime now) {
        requireStatus(PurchaseOrderStatus.ACCEPTED, "marked as shipped");
        status = PurchaseOrderStatus.SHIPPED;
        shipmentReference = blankToNull(reference);
        if (note != null && !note.isBlank()) {
            supplierNote = note.trim();
        }
        shippedAt = now;
    }

    // ------------------------------------------------------------------ factory side

    /** Total = the sum of the line amounts. */
    public void recalculateTotal() {
        totalAmount = lines.stream().map(PurchaseOrderLine::getLineAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Goods received against one of this order's lines; may be part of the line. The order is
     * PARTIALLY_RECEIVED until every line has arrived in full, then RECEIVED.
     */
    public void receive(PurchaseOrderLine line, BigDecimal quantity) {
        if (!PurchaseOrderStatus.RECEIVABLE.contains(status)) {
            String why = status == PurchaseOrderStatus.SENT ? " (waiting for the supplier to accept it)" : "";
            throw new BusinessRuleViolationException("Purchase order " + poNumber + " is " + status
                    + " and cannot be received" + why + ".");
        }
        if (!lines.contains(line)) {
            throw new BusinessRuleViolationException("That line is not on purchase order " + poNumber + ".");
        }
        line.receive(quantity);
        status = isFullyReceived() ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED;
    }

    /** The factory withdraws the order. Only possible before the goods have shipped. */
    public void cancel(String reason) {
        if (status != PurchaseOrderStatus.SENT && status != PurchaseOrderStatus.ACCEPTED) {
            throw new BusinessRuleViolationException("Only purchase orders that have not shipped can be cancelled; "
                    + poNumber + " is " + status + ".");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A cancellation reason is required.");
        }
        status = PurchaseOrderStatus.CANCELLED;
        cancellationReason = reason.trim();
    }

    /** Still expecting goods (counted as "on order" when sourcing shortages). */
    public boolean isOpen() {
        return PurchaseOrderStatus.OPEN.contains(status);
    }

    /** True once every line has been received in full. */
    public boolean isFullyReceived() {
        return !lines.isEmpty() && lines.stream().allMatch(PurchaseOrderLine::isFullyReceived);
    }

    /** True if any line has been (partly) received. */
    public boolean hasReceipts() {
        return lines.stream().anyMatch(l -> l.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0);
    }

    private void requireStatus(PurchaseOrderStatus required, String action) {
        if (status != required) {
            throw new BusinessRuleViolationException("Purchase order " + poNumber + " is " + status
                    + "; only a " + required + " order can be " + action + ".");
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
