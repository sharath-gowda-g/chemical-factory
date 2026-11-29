package com.zs.sales.model;

import com.zs.common.money.Money;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.model.BaseEntity;
import com.zs.customer.model.Customer;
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
@Table(name = "sales_orders")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesOrder extends BaseEntity {

    @Column(name = "order_number", nullable = false, unique = true, length = 50)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "total_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal totalAmount;

    @Column(name = "total_cost", precision = 15, scale = 2)
    private BigDecimal totalCost;

    @Column(name = "gross_profit", precision = 15, scale = 2)
    private BigDecimal grossProfit;

    @Column(name = "profit_margin_percentage", precision = 7, scale = 2)
    private BigDecimal profitMarginPercentage;

    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    private SalesOrderStatus status = SalesOrderStatus.CONFIRMED;

    @Builder.Default
    @Column(name = "currency", length = 10)
    private String currency = "INR";

    @Column(name = "shipping_address", length = 500)
    private String shippingAddress;

    @Column(name = "notes", length = 500)
    private String notes;

    /** Why the order was cancelled (set only when status is CANCELLED). */
    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /** The chemicals on this order, in line order. */
    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<SalesOrderLine> lines = new ArrayList<>();

    public void addLine(SalesOrderLine line) {
        if (status != SalesOrderStatus.CONFIRMED) {
            throw new BusinessRuleViolationException("Lines can only be added to a confirmed order.");
        }
        boolean duplicate = lines.stream().anyMatch(l -> l.getProduct().getId() != null
                && l.getProduct().getId().equals(line.getProduct().getId()));
        if (duplicate) {
            throw new BusinessRuleViolationException("Each chemical may appear only once per order.");
        }
        line.attachTo(this, lines.size() + 1);
        lines.add(line);
    }

    /** Header totals = the sum of the lines; margin on revenue. */
    public void recalculateTotals() {
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        for (SalesOrderLine line : lines) {
            revenue = revenue.add(line.getLineAmount());
            cost = cost.add(line.getLineCost() != null ? line.getLineCost() : BigDecimal.ZERO);
        }
        totalAmount = revenue;
        totalCost = cost;
        grossProfit = revenue.subtract(cost);
        profitMarginPercentage = Money.marginPercent(grossProfit, revenue);
    }

    /** Dispatched to the customer. Only a confirmed order can be delivered, once. */
    public void markDelivered() {
        if (status == SalesOrderStatus.DELIVERED) {
            throw new BusinessRuleViolationException("Sales order " + orderNumber + " is already delivered.");
        }
        if (status == SalesOrderStatus.CANCELLED) {
            throw new BusinessRuleViolationException("Cannot deliver cancelled sales order " + orderNumber);
        }
        recalculateTotals();
        status = SalesOrderStatus.DELIVERED;
    }

    /** Cancels a confirmed order with a reason. */
    public void cancel(String reason) {
        if (status != SalesOrderStatus.CONFIRMED) {
            throw new BusinessRuleViolationException("Only confirmed orders can be cancelled; " + orderNumber + " is " + status + ".");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A cancellation reason is required.");
        }
        status = SalesOrderStatus.CANCELLED;
        cancellationReason = reason.trim();
    }
}
