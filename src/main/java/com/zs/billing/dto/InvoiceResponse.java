package com.zs.billing.dto;

import com.zs.common.enums.InvoiceStatus;
import com.zs.common.enums.PaymentMethod;
import com.zs.common.enums.SupplyType;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A GST tax invoice, ready to display or print. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceResponse {

    private Long id;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    private InvoiceStatus status;
    private String cancellationReason;

    private Long salesOrderId;
    private String salesOrderNumber;
    private Long customerId;
    private String customerCode;

    private String sellerName;
    private String sellerGstin;
    private String sellerStateCode;
    private String sellerStateName;
    private String sellerAddress;

    private String buyerName;
    private String buyerGstin;
    private String buyerAddress;
    private String placeOfSupply;
    private String placeOfSupplyName;
    /** INTRA_STATE: CGST + SGST; INTER_STATE: IGST. */
    private SupplyType supplyType;

    private BigDecimal taxableAmount;
    private BigDecimal cgstAmount;
    private BigDecimal sgstAmount;
    private BigDecimal igstAmount;
    private BigDecimal totalTax;
    private BigDecimal roundOff;
    private BigDecimal grandTotal;
    private String amountInWords;
    private BigDecimal amountPaid;
    private BigDecimal outstandingAmount;
    private Long daysOverdue;
    private String currency;
    private LocalDateTime createdAt;

    private List<Line> lines;
    /** Tax totals per GST rate, as shown in the tax summary of an invoice. */
    private List<TaxBreakup> taxBreakup;
    private List<PaymentView> payments;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Line {
        private Integer lineNumber;
        private Long productId;
        private String productCode;
        private String description;
        private String hsnCode;
        private BigDecimal quantity;
        private UnitOfMeasure unit;
        private BigDecimal unitPrice;
        private BigDecimal taxableValue;
        private BigDecimal gstRate;
        private BigDecimal cgstAmount;
        private BigDecimal sgstAmount;
        private BigDecimal igstAmount;
        private BigDecimal lineTotal;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TaxBreakup {
        private BigDecimal gstRate;
        private BigDecimal taxableValue;
        private BigDecimal cgstAmount;
        private BigDecimal sgstAmount;
        private BigDecimal igstAmount;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentView {
        private Long id;
        private LocalDate paymentDate;
        private BigDecimal amount;
        private PaymentMethod method;
        private String reference;
        private String notes;
        private String recordedBy;
    }
}
