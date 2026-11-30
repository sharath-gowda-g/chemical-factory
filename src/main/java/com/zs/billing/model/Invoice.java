package com.zs.billing.model;

import com.zs.common.enums.InvoiceStatus;
import com.zs.common.enums.SupplyType;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.model.BaseEntity;
import com.zs.customer.model.Customer;
import com.zs.sales.model.SalesOrder;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A GST tax invoice for one delivered sales order. Seller and buyer details are copied onto it when
 * it is issued, so later changes to the customer or the factory settings never alter it.
 * <p>
 * Life cycle: ISSUED -> PARTIALLY_PAID -> PAID; an invoice with no payments can be CANCELLED.
 */
@Entity
@Table(name = "invoices")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invoice extends BaseEntity {

    @Column(name = "invoice_number", nullable = false, unique = true, length = 30)
    private String invoiceNumber;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_order_id", nullable = false, unique = true)
    private SalesOrder salesOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "seller_name", nullable = false, length = 150)
    private String sellerName;

    @Column(name = "seller_gstin", nullable = false, length = 15)
    private String sellerGstin;

    @Column(name = "seller_state_code", nullable = false, length = 2)
    private String sellerStateCode;

    @Column(name = "seller_address", length = 500)
    private String sellerAddress;

    @Column(name = "buyer_name", nullable = false, length = 150)
    private String buyerName;

    @Column(name = "buyer_gstin", length = 50)
    private String buyerGstin;

    @Column(name = "buyer_address", length = 500)
    private String buyerAddress;

    /** State code of the place of supply (the buyer's state). */
    @Column(name = "place_of_supply", nullable = false, length = 2)
    private String placeOfSupply;

    @Enumerated(EnumType.STRING)
    @Column(name = "supply_type", nullable = false, length = 20)
    private SupplyType supplyType;

    @Column(name = "taxable_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal taxableAmount;

    @Column(name = "cgst_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal cgstAmount;

    @Column(name = "sgst_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal sgstAmount;

    @Column(name = "igst_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal igstAmount;

    @Column(name = "round_off", precision = 15, scale = 2, nullable = false)
    private BigDecimal roundOff;

    @Column(name = "grand_total", precision = 15, scale = 2, nullable = false)
    private BigDecimal grandTotal;

    @Builder.Default
    @Column(name = "amount_paid", precision = 15, scale = 2, nullable = false)
    private BigDecimal amountPaid = BigDecimal.ZERO.setScale(2);

    @Builder.Default
    @Column(name = "currency", nullable = false, length = 10)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 20)
    private InvoiceStatus status = InvoiceStatus.ISSUED;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<InvoiceLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
    @OrderBy("paymentDate ASC, id ASC")
    @Builder.Default
    private List<Payment> payments = new ArrayList<>();

    /** Adds a line while the invoice is being prepared; totals are set by {@link #applyTotals}. */
    public void addLine(InvoiceLine line) {
        if (getId() != null) {
            throw new BusinessRuleViolationException("An issued invoice cannot be changed.");
        }
        line.attachTo(this, lines.size() + 1);
        lines.add(line);
    }

    /** Sets the header totals from the lines and the rupee rounding. */
    public void applyTotals(BigDecimal roundOffAmount, BigDecimal grand) {
        taxableAmount = sum(InvoiceLine::getTaxableValue);
        cgstAmount = sum(InvoiceLine::getCgstAmount);
        sgstAmount = sum(InvoiceLine::getSgstAmount);
        igstAmount = sum(InvoiceLine::getIgstAmount);
        roundOff = roundOffAmount;
        grandTotal = grand;
    }

    /**
     * Records money received. Never more than is outstanding; the invoice becomes PAID when settled.
     *
     * @throws BusinessRuleViolationException if the invoice is cancelled or already paid, or the amount is too large
     */
    public void recordPayment(Payment payment) {
        if (status == InvoiceStatus.CANCELLED || status == InvoiceStatus.PAID) {
            throw new BusinessRuleViolationException("Invoice " + invoiceNumber + " is " + status + "; no payment can be recorded.");
        }
        BigDecimal amount = payment.getAmount() == null ? null : payment.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Payment amount must be positive.");
        }
        if (amount.compareTo(outstandingAmount()) > 0) {
            throw new BusinessRuleViolationException("Payment of ₹" + amount.toPlainString() + " is more than the ₹"
                    + outstandingAmount().toPlainString() + " outstanding on invoice " + invoiceNumber + ".");
        }
        if (payment.getPaymentDate() == null || payment.getPaymentDate().isBefore(invoiceDate)) {
            throw new BusinessRuleViolationException("Payment date cannot be before the invoice date " + invoiceDate + ".");
        }
        payment.attachTo(this);
        payments.add(payment);
        amountPaid = amountPaid.add(amount);
        status = outstandingAmount().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.PARTIALLY_PAID;
    }

    /** Cancels an invoice no payment has been received against. */
    public void cancel(String reason) {
        if (status != InvoiceStatus.ISSUED) {
            throw new BusinessRuleViolationException("Only an unpaid invoice can be cancelled; " + invoiceNumber + " is " + status + ".");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A cancellation reason is required.");
        }
        status = InvoiceStatus.CANCELLED;
        cancellationReason = reason.trim();
    }

    public BigDecimal totalTax() {
        return cgstAmount.add(sgstAmount).add(igstAmount);
    }

    /** Still to be paid (zero for cancelled invoices). */
    public BigDecimal outstandingAmount() {
        return status == InvoiceStatus.CANCELLED ? BigDecimal.ZERO.setScale(2) : grandTotal.subtract(amountPaid);
    }

    /** Days past the due date with money still outstanding (0 if not overdue). */
    public long daysOverdue(LocalDate today) {
        if (outstandingAmount().signum() == 0 || !today.isAfter(dueDate)) {
            return 0;
        }
        return java.time.temporal.ChronoUnit.DAYS.between(dueDate, today);
    }

    private BigDecimal sum(java.util.function.Function<InvoiceLine, BigDecimal> field) {
        return lines.stream().map(field).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }
}
