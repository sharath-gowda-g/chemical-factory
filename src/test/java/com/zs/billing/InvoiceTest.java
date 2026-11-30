package com.zs.billing;

import com.zs.billing.model.Invoice;
import com.zs.billing.model.Payment;
import com.zs.common.enums.InvoiceStatus;
import com.zs.common.enums.PaymentMethod;
import com.zs.common.exception.BusinessRuleViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Payment and cancellation rules of an invoice. */
class InvoiceTest {

    private static final LocalDate ISSUED = LocalDate.of(2026, 6, 1);
    private Invoice invoice;

    @BeforeEach
    void setUp() {
        invoice = Invoice.builder().invoiceNumber("INV/2026-27/000001").invoiceDate(ISSUED).dueDate(ISSUED.plusDays(30))
                .grandTotal(new BigDecimal("11800.00")).build();
    }

    private static Payment pay(String amount, LocalDate date) {
        return Payment.builder().amount(new BigDecimal(amount)).paymentDate(date).method(PaymentMethod.UPI).build();
    }

    @Test
    @DisplayName("Part payments, then PAID; never more than outstanding; nothing after it is paid")
    void payments() {
        invoice.recordPayment(pay("5000", ISSUED.plusDays(5)));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PARTIALLY_PAID);
        assertThat(invoice.outstandingAmount()).isEqualByComparingTo("6800");
        assertThatThrownBy(() -> invoice.recordPayment(pay("6800.01", ISSUED.plusDays(6))))
                .hasMessageContaining("more than the ₹6800.00 outstanding");
        invoice.recordPayment(pay("6800", ISSUED.plusDays(6)));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(invoice.outstandingAmount()).isEqualByComparingTo("0");
        assertThatThrownBy(() -> invoice.recordPayment(pay("1", ISSUED.plusDays(7)))).hasMessageContaining("PAID");
        assertThatThrownBy(() -> invoice.cancel("wrong")).hasMessageContaining("Only an unpaid invoice");
    }

    @Test
    @DisplayName("A payment cannot be dated before the invoice")
    void paymentDate() {
        assertThatThrownBy(() -> invoice.recordPayment(pay("10", ISSUED.minusDays(1))))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    @DisplayName("Overdue days count only while money is outstanding")
    void overdue() {
        assertThat(invoice.daysOverdue(ISSUED.plusDays(30))).isZero();
        assertThat(invoice.daysOverdue(ISSUED.plusDays(45))).isEqualTo(15);
        invoice.recordPayment(pay("11800", ISSUED.plusDays(40)));
        assertThat(invoice.daysOverdue(ISSUED.plusDays(45))).isZero();
    }

    @Test
    @DisplayName("An unpaid invoice can be cancelled with a reason; then it owes nothing")
    void cancel() {
        assertThatThrownBy(() -> invoice.cancel(" ")).hasMessageContaining("reason is required");
        invoice.cancel("Raised in error");
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CANCELLED);
        assertThat(invoice.outstandingAmount()).isEqualByComparingTo("0");
        assertThatThrownBy(() -> invoice.recordPayment(pay("1", ISSUED))).hasMessageContaining("CANCELLED");
    }
}
