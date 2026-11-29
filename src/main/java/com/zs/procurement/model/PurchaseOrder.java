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
    private PurchaseOrderStatus status = PurchaseOrderStatus.APPROVED;

    @Builder.Default
    @Column(name = "currency", length = 10)
    private String currency = "INR";

    @Column(name = "notes", length = 500)
    private String notes;

    /** Why the order was cancelled (set only when status is CANCELLED). */
    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** The chemicals on this purchase order, in line order. */
    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    public void addLine(PurchaseOrderLine line) {
        if (status != PurchaseOrderStatus.APPROVED || hasReceipts()) {
            throw new BusinessRuleViolationException("Lines can only be added to an open purchase order with no receipts.");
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

    /** Total = the sum of the line amounts. */
    public void recalculateTotal() {
        totalAmount = lines.stream().map(PurchaseOrderLine::getLineAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Goods received against one of this order's lines; the order is RECEIVED once every line is. */
    public void receive(PurchaseOrderLine line, BigDecimal quantity) {
        if (status != PurchaseOrderStatus.APPROVED) {
            throw new BusinessRuleViolationException("Purchase order " + poNumber + " is " + status + " and cannot be received.");
        }
        if (!lines.contains(line)) {
            throw new BusinessRuleViolationException("That line is not on purchase order " + poNumber + ".");
        }
        line.receive(quantity);
        if (isFullyReceived()) {
            status = PurchaseOrderStatus.RECEIVED;
        }
    }

    /** Cancels an order none of whose lines has been received yet. */
    public void cancel(String reason) {
        if (status != PurchaseOrderStatus.APPROVED || hasReceipts()) {
            String state = status == PurchaseOrderStatus.APPROVED ? "partly received" : status.name();
            throw new BusinessRuleViolationException("Only purchase orders not yet received can be cancelled; "
                    + poNumber + " is " + state + ".");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A cancellation reason is required.");
        }
        status = PurchaseOrderStatus.CANCELLED;
        cancellationReason = reason.trim();
    }

    /** True once every line has been received in full. */
    public boolean isFullyReceived() {
        return !lines.isEmpty() && lines.stream().allMatch(PurchaseOrderLine::isFullyReceived);
    }

    /** True if any line has been (partly) received. */
    public boolean hasReceipts() {
        return lines.stream().anyMatch(l -> l.getReceivedQuantity().compareTo(BigDecimal.ZERO) > 0);
    }
}
