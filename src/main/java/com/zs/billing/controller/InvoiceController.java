package com.zs.billing.controller;

import com.zs.billing.dto.InvoiceResponse;
import com.zs.billing.dto.OutstandingReport;
import com.zs.billing.dto.PaymentRequest;
import com.zs.billing.service.InvoiceService;
import com.zs.common.response.ApiResponse;
import com.zs.common.dto.CancelRequest;
import com.zs.common.enums.InvoiceStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
@Tag(name = "Invoices & Payments", description = "GST tax invoices for delivered orders, customer payments and outstanding")
public class InvoiceController {

    private final InvoiceService invoiceService;

    @GetMapping
    @Operation(summary = "Invoices, newest first; optionally filtered by status and/or customer")
    public ResponseEntity<ApiResponse<List<InvoiceResponse>>> getInvoices(@RequestParam(required = false) InvoiceStatus status,
                                                                          @RequestParam(required = false) Long customerId) {
        return ResponseEntity.ok(ApiResponse.ok(invoiceService.getInvoices(status, customerId)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "One invoice with its lines, tax summary and payments")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoice(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(invoiceService.getInvoice(id)));
    }

    @GetMapping("/sales-order/{salesOrderId}")
    @Operation(summary = "The invoice of a sales order")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoiceForSalesOrder(@PathVariable Long salesOrderId) {
        return ResponseEntity.ok(ApiResponse.ok(invoiceService.getInvoiceForSalesOrder(salesOrderId)));
    }

    @PostMapping("/sales-order/{salesOrderId}")
    @Operation(summary = "Issue the invoice for a delivered order that has none (e.g. delivered before invoicing existed)")
    public ResponseEntity<ApiResponse<InvoiceResponse>> issueForSalesOrder(@PathVariable Long salesOrderId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(invoiceService.issueForSalesOrder(salesOrderId), "Invoice issued"));
    }

    @PostMapping("/{id}/payments")
    @Operation(summary = "Record a payment received against an invoice")
    public ResponseEntity<ApiResponse<InvoiceResponse>> recordPayment(Authentication authentication, @PathVariable Long id,
                                                                      @Valid @RequestBody PaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                invoiceService.recordPayment(id, request, authentication.getName()), "Payment recorded"));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an invoice that has no payments, with a reason")
    public ResponseEntity<ApiResponse<InvoiceResponse>> cancelInvoice(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(invoiceService.cancelInvoice(id, request.getReason()), "Invoice cancelled"));
    }

    @GetMapping("/outstanding")
    @Operation(summary = "Money owed per customer, aged by days past due")
    public ResponseEntity<ApiResponse<OutstandingReport>> getOutstanding() {
        return ResponseEntity.ok(ApiResponse.ok(invoiceService.getOutstandingReport()));
    }
}
