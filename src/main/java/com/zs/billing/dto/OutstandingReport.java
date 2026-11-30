package com.zs.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Money customers still owe, with ageing by days past due date.
 *
 * @param asOf      the date the ageing is computed for
 * @param total     sum of all customers
 * @param customers one row per customer with something outstanding, largest first
 */
public record OutstandingReport(LocalDate asOf, Row total, List<Row> customers) {

    /**
     * @param notYetDue outstanding on invoices whose due date has not passed
     * @param days1to30 ... and so on: outstanding by days overdue
     */
    public record Row(Long customerId, String customerCode, String customerName, int openInvoices,
                      BigDecimal outstanding, BigDecimal notYetDue, BigDecimal days1to30, BigDecimal days31to60,
                      BigDecimal days61to90, BigDecimal over90Days) {
    }
}
