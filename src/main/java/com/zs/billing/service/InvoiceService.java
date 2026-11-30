package com.zs.billing.service;

import com.zs.audit.Audited;
import com.zs.billing.config.BillingProperties;
import com.zs.billing.dto.InvoiceResponse;
import com.zs.billing.dto.OutstandingReport;
import com.zs.billing.dto.PaymentRequest;
import com.zs.billing.model.Invoice;
import com.zs.billing.model.InvoiceLine;
import com.zs.billing.model.Payment;
import com.zs.billing.repository.InvoiceRepository;
import com.zs.billing.service.GstCalculator.LineTax;
import com.zs.billing.service.GstCalculator.Rounded;
import com.zs.common.enums.InvoiceStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.SupplyType;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.common.money.AmountInWords;
import com.zs.common.tax.GstStates;
import com.zs.customer.model.Customer;
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * GST tax invoices and customer payments.
 * <ul>
 *   <li>An invoice is issued automatically when a sales order is delivered (one per order), in the
 *       same transaction, so a delivered order always has its invoice.</li>
 *   <li>Place of supply is the customer's GST state (explicit state code, else from the GSTIN). Same
 *       state as the factory: CGST + SGST; another state: IGST.</li>
 *   <li>Payments are recorded against an invoice, never more than is outstanding.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InvoiceService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");
    private static final EnumSet<InvoiceStatus> OPEN = EnumSet.of(InvoiceStatus.ISSUED, InvoiceStatus.PARTIALLY_PAID);

    private final InvoiceRepository invoiceRepository;
    private final SalesOrderService salesOrderService;
    private final BillingProperties billing;
    private final Clock clock;

    /** Issues the invoice for an order as soon as it is delivered (inside the dispatch transaction). */
    @EventListener
    @Transactional
    public void onSalesOrderDelivered(SalesOrderDeliveredEvent event) {
        if (!invoiceRepository.existsBySalesOrderId(event.salesOrderId())) {
            issue(salesOrderService.getSalesOrderEntity(event.salesOrderId()));
        }
    }

    /**
     * Issues the invoice for a delivered order that does not have one yet (for example an order
     * delivered before invoicing existed).
     *
     * @throws BusinessRuleViolationException if the order is not delivered
     * @throws DuplicateResourceException     if it already has an invoice
     */
    @Transactional
    @Audited(action = "INVOICE_ISSUED", entityType = "Invoice",
            details = "#result.invoiceNumber + ' for ' + #result.salesOrderNumber + ': ₹' + #result.grandTotal")
    public InvoiceResponse issueForSalesOrder(Long salesOrderId) {
        SalesOrder order = salesOrderService.getSalesOrderEntity(salesOrderId);
        if (order.getStatus() != SalesOrderStatus.DELIVERED) {
            throw new BusinessRuleViolationException("Sales order " + order.getOrderNumber() + " is " + order.getStatus()
                    + "; only delivered orders are invoiced.");
        }
        if (invoiceRepository.existsBySalesOrderId(salesOrderId)) {
            throw new DuplicateResourceException("Invoice", "salesOrder", order.getOrderNumber());
        }
        return toResponse(issue(order));
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> getInvoices(InvoiceStatus status, Long customerId) {
        List<Invoice> invoices = customerId != null
                ? invoiceRepository.findByCustomerId(customerId, NEWEST_FIRST)
                : status != null ? invoiceRepository.findByStatusIn(List.of(status), NEWEST_FIRST)
                : invoiceRepository.findAll(NEWEST_FIRST);
        return invoices.stream()
                .filter(i -> status == null || i.getStatus() == status)
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getInvoice(Long id) {
        return toResponse(getEntity(id));
    }

    @Transactional(readOnly = true)
    public InvoiceResponse getInvoiceForSalesOrder(Long salesOrderId) {
        return toResponse(invoiceRepository.findBySalesOrderId(salesOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "salesOrderId", salesOrderId)));
    }

    /** A customer's own invoices (customer portal). */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> getInvoicesForCustomer(Long customerId) {
        return invoiceRepository.findByCustomerId(customerId, NEWEST_FIRST).stream().map(this::toResponse).toList();
    }

    /** One invoice, only if it belongs to the customer (others are reported as not found). */
    @Transactional(readOnly = true)
    public InvoiceResponse getInvoiceForCustomer(Long id, Long customerId) {
        Invoice invoice = getEntity(id);
        if (!invoice.getCustomer().getId().equals(customerId)) {
            throw new ResourceNotFoundException("Invoice", "id", id);
        }
        return toResponse(invoice);
    }

    /**
     * Records a payment received from the customer.
     *
     * @throws BusinessRuleViolationException if the invoice is cancelled or paid, or the amount exceeds what is outstanding
     */
    @Transactional
    @Audited(action = "PAYMENT_RECORDED", entityType = "Invoice",
            details = "#result.invoiceNumber + ': ₹' + #request.amount + ' by ' + #request.method + ', outstanding ₹' + #result.outstandingAmount")
    public InvoiceResponse recordPayment(Long invoiceId, PaymentRequest request, String recordedBy) {
        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        invoice.recordPayment(Payment.builder()
                .paymentDate(request.getPaymentDate() != null ? request.getPaymentDate() : today())
                .amount(request.getAmount())
                .method(request.getMethod())
                .reference(blankToNull(request.getReference()))
                .notes(blankToNull(request.getNotes()))
                .recordedBy(recordedBy)
                .build());
        return toResponse(invoiceRepository.save(invoice));
    }

    /** Cancels an invoice with no payments. */
    @Transactional
    @Audited(action = "INVOICE_CANCELLED", entityType = "Invoice", details = "#result.invoiceNumber + ': ' + #reason")
    public InvoiceResponse cancelInvoice(Long id, String reason) {
        Invoice invoice = getEntity(id);
        invoice.cancel(reason);
        return toResponse(invoiceRepository.save(invoice));
    }

    /** Outstanding per customer, aged by days past the due date. */
    @Transactional(readOnly = true)
    public OutstandingReport getOutstandingReport() {
        LocalDate today = today();
        Map<Long, Aging> byCustomer = new LinkedHashMap<>();
        Aging total = new Aging(null);
        for (Invoice invoice : invoiceRepository.findByStatusIn(OPEN, Sort.by("dueDate"))) {
            byCustomer.computeIfAbsent(invoice.getCustomer().getId(), id -> new Aging(invoice.getCustomer())).add(invoice, today);
            total.add(invoice, today);
        }
        List<OutstandingReport.Row> rows = byCustomer.values().stream()
                .map(Aging::toRow)
                .sorted(Comparator.comparing(OutstandingReport.Row::outstanding).reversed())
                .toList();
        return new OutstandingReport(today, total.toRow(), rows);
    }

    // ------------------------------------------------------------------ internals

    private Invoice issue(SalesOrder order) {
        Customer customer = order.getCustomer();
        LocalDate invoiceDate = today();
        String placeOfSupply = customer.gstStateCode();
        if (placeOfSupply == null) {
            // Unknown buyer state: treat as a local (intra-state) supply and say so in the log.
            placeOfSupply = billing.sellerStateCode();
            log.warn("Customer {} has no GST state (no state code or valid GSTIN); invoicing {} as intra-state.",
                    customer.getCustomerCode(), order.getOrderNumber());
        }
        SupplyType supplyType = GstCalculator.supplyType(billing.sellerStateCode(), placeOfSupply);

        Invoice invoice = Invoice.builder()
                .invoiceNumber(nextInvoiceNumber(invoiceDate))
                .salesOrder(order)
                .customer(customer)
                .invoiceDate(invoiceDate)
                .dueDate(invoiceDate.plusDays(billing.paymentTermsDays()))
                .sellerName(billing.sellerName())
                .sellerGstin(billing.sellerGstin())
                .sellerStateCode(billing.sellerStateCode())
                .sellerAddress(billing.sellerAddress())
                .buyerName(customer.getName())
                .buyerGstin(customer.getGstNumber())
                .buyerAddress(order.getShippingAddress() != null && !order.getShippingAddress().isBlank()
                        ? order.getShippingAddress() : customer.getAddress())
                .placeOfSupply(placeOfSupply)
                .supplyType(supplyType)
                .build();

        for (SalesOrderLine line : order.getLines()) {
            BigDecimal rate = line.getProduct().getGstRate();
            LineTax tax = GstCalculator.lineTax(line.getLineAmount(), rate, supplyType);
            invoice.addLine(InvoiceLine.builder()
                    .product(line.getProduct())
                    .description(line.getProduct().getName())
                    .hsnCode(line.getProduct().getHsnCode())
                    .quantity(line.getOrderedQuantity())
                    .unit(line.getUnit())
                    .unitPrice(line.getUnitPrice())
                    .taxableValue(tax.taxable())
                    .gstRate(rate)
                    .cgstAmount(tax.cgst())
                    .sgstAmount(tax.sgst())
                    .igstAmount(tax.igst())
                    .lineTotal(tax.lineTotal())
                    .build());
        }
        BigDecimal exact = invoice.getLines().stream().map(InvoiceLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        Rounded rounded = GstCalculator.roundToRupee(exact);
        invoice.applyTotals(rounded.roundOff(), rounded.grandTotal());

        Invoice saved = invoiceRepository.save(invoice);
        log.info("Issued invoice {} for {}: ₹{} ({})", saved.getInvoiceNumber(), order.getOrderNumber(),
                saved.getGrandTotal(), supplyType);
        return saved;
    }

    /** INV/&lt;financial year&gt;/&lt;number&gt;, e.g. INV/2026-27/000042 (the Indian financial year starts on 1 April). */
    private String nextInvoiceNumber(LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return String.format("INV/%d-%02d/%06d", startYear, (startYear + 1) % 100, invoiceRepository.nextInvoiceNumberSequence());
    }

    private Invoice getEntity(Long id) {
        return invoiceRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", id));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private InvoiceResponse toResponse(Invoice i) {
        Map<BigDecimal, InvoiceResponse.TaxBreakup> breakup = new TreeMap<>();
        for (InvoiceLine l : i.getLines()) {
            InvoiceResponse.TaxBreakup b = breakup.computeIfAbsent(l.getGstRate().stripTrailingZeros(), r -> InvoiceResponse.TaxBreakup.builder()
                    .gstRate(l.getGstRate()).taxableValue(zero()).cgstAmount(zero()).sgstAmount(zero()).igstAmount(zero()).build());
            b.setTaxableValue(b.getTaxableValue().add(l.getTaxableValue()));
            b.setCgstAmount(b.getCgstAmount().add(l.getCgstAmount()));
            b.setSgstAmount(b.getSgstAmount().add(l.getSgstAmount()));
            b.setIgstAmount(b.getIgstAmount().add(l.getIgstAmount()));
        }
        return InvoiceResponse.builder()
                .id(i.getId())
                .invoiceNumber(i.getInvoiceNumber())
                .invoiceDate(i.getInvoiceDate())
                .dueDate(i.getDueDate())
                .status(i.getStatus())
                .cancellationReason(i.getCancellationReason())
                .salesOrderId(i.getSalesOrder().getId())
                .salesOrderNumber(i.getSalesOrder().getOrderNumber())
                .customerId(i.getCustomer().getId())
                .customerCode(i.getCustomer().getCustomerCode())
                .sellerName(i.getSellerName())
                .sellerGstin(i.getSellerGstin())
                .sellerStateCode(i.getSellerStateCode())
                .sellerStateName(GstStates.nameOf(i.getSellerStateCode()))
                .sellerAddress(i.getSellerAddress())
                .buyerName(i.getBuyerName())
                .buyerGstin(i.getBuyerGstin())
                .buyerAddress(i.getBuyerAddress())
                .placeOfSupply(i.getPlaceOfSupply())
                .placeOfSupplyName(GstStates.nameOf(i.getPlaceOfSupply()))
                .supplyType(i.getSupplyType())
                .taxableAmount(i.getTaxableAmount())
                .cgstAmount(i.getCgstAmount())
                .sgstAmount(i.getSgstAmount())
                .igstAmount(i.getIgstAmount())
                .totalTax(i.totalTax())
                .roundOff(i.getRoundOff())
                .grandTotal(i.getGrandTotal())
                .amountInWords(AmountInWords.rupees(i.getGrandTotal()))
                .amountPaid(i.getAmountPaid())
                .outstandingAmount(i.outstandingAmount())
                .daysOverdue(i.daysOverdue(today()))
                .currency(i.getCurrency())
                .createdAt(i.getCreatedAt())
                .lines(i.getLines().stream().map(l -> InvoiceResponse.Line.builder()
                        .lineNumber(l.getLineNumber())
                        .productId(l.getProduct().getId())
                        .productCode(l.getProduct().getCode())
                        .description(l.getDescription())
                        .hsnCode(l.getHsnCode())
                        .quantity(l.getQuantity())
                        .unit(l.getUnit())
                        .unitPrice(l.getUnitPrice())
                        .taxableValue(l.getTaxableValue())
                        .gstRate(l.getGstRate())
                        .cgstAmount(l.getCgstAmount())
                        .sgstAmount(l.getSgstAmount())
                        .igstAmount(l.getIgstAmount())
                        .lineTotal(l.getLineTotal())
                        .build()).toList())
                .taxBreakup(new ArrayList<>(breakup.values()))
                .payments(i.getPayments().stream().map(p -> InvoiceResponse.PaymentView.builder()
                        .id(p.getId())
                        .paymentDate(p.getPaymentDate())
                        .amount(p.getAmount())
                        .method(p.getMethod())
                        .reference(p.getReference())
                        .notes(p.getNotes())
                        .recordedBy(p.getRecordedBy())
                        .build()).toList())
                .build();
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    /** Running ageing totals for one customer (or for everybody). */
    private static final class Aging {
        private final Customer customer;
        private int count;
        private BigDecimal outstanding = zero();
        private BigDecimal notYetDue = zero();
        private BigDecimal d30 = zero();
        private BigDecimal d60 = zero();
        private BigDecimal d90 = zero();
        private BigDecimal over90 = zero();

        Aging(Customer customer) {
            this.customer = customer;
        }

        void add(Invoice invoice, LocalDate today) {
            BigDecimal amount = invoice.outstandingAmount();
            long overdue = invoice.daysOverdue(today);
            count++;
            outstanding = outstanding.add(amount);
            if (overdue == 0) {
                notYetDue = notYetDue.add(amount);
            } else if (overdue <= 30) {
                d30 = d30.add(amount);
            } else if (overdue <= 60) {
                d60 = d60.add(amount);
            } else if (overdue <= 90) {
                d90 = d90.add(amount);
            } else {
                over90 = over90.add(amount);
            }
        }

        OutstandingReport.Row toRow() {
            return new OutstandingReport.Row(customer != null ? customer.getId() : null,
                    customer != null ? customer.getCustomerCode() : null, customer != null ? customer.getName() : "All customers",
                    count, outstanding, notYetDue, d30, d60, d90, over90);
        }
    }
}
