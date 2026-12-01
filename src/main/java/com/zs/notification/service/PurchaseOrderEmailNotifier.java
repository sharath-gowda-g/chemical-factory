package com.zs.notification.service;

import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.event.PurchaseOrderEvent;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.util.stream.Collectors;

/**
 * Emails the people involved in a purchase order:
 * <ul>
 *   <li>the <b>supplier</b> when an order is placed with it or cancelled;</li>
 *   <li>the factory's <b>purchasing team</b> ({@code app.procurement.notify-email}) when a supplier
 *       accepts or ships an order, or rejects one (with how it was re-ordered elsewhere).</li>
 * </ul>
 * Runs only after the change has committed, on a background thread, so a slow or failing mail
 * server never delays or undoes the business action.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderEmailNotifier {

    private final PurchaseOrderService purchaseOrderService;
    private final SupplierService supplierService;
    private final MailService mailService;

    @Value("${app.base-url:http://localhost:8090}")
    private String baseUrl;

    /** Purchasing team mailbox; when blank, no internal notifications are sent. */
    @Value("${app.procurement.notify-email:}")
    private String purchasingEmail;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPurchaseOrderEvent(PurchaseOrderEvent event) {
        try {
            PurchaseOrderResponse po = purchaseOrderService.getPurchaseOrderById(event.purchaseOrderId());
            switch (event.type()) {
                case PLACED -> toSupplier(po, "New purchase order " + po.getPoNumber(),
                        "We have placed a new purchase order with you. Please accept it with a delivery date, or reject it, in the supplier portal.");
                case CANCELLED -> toSupplier(po, "Purchase order " + po.getPoNumber() + " cancelled",
                        "We have cancelled this purchase order. Reason: " + po.getCancellationReason() + ". Please do not ship it.");
                case ACCEPTED -> toPurchasing(po, po.getPoNumber() + " accepted by " + po.getSupplierCode(),
                        po.getSupplierName() + " accepted the order and will deliver by " + po.getExpectedDeliveryDate() + "."
                                + note(po.getSupplierNote()));
                case SHIPPED -> toPurchasing(po, po.getPoNumber() + " shipped by " + po.getSupplierCode(),
                        po.getSupplierName() + " has dispatched the goods."
                                + (po.getShipmentReference() != null ? " Reference: " + po.getShipmentReference() + "." : "")
                                + note(po.getSupplierNote()) + " Receive them into quarantine when they arrive.");
                case RESOURCED -> toPurchasing(po, po.getPoNumber() + " rejected by " + po.getSupplierCode(),
                        event.detail());
                case REJECTED -> { /* reported together with the re-ordering (RESOURCED) */ }
            }
        } catch (Exception e) {
            log.warn("Could not prepare the email for purchase order {} ({}): {}",
                    event.purchaseOrderId(), event.type(), e.getMessage());
        }
    }

    private void toSupplier(PurchaseOrderResponse po, String subject, String intro) {
        String email = supplierService.getSupplierById(po.getSupplierId()).getEmail();
        if (email == null || email.isBlank()) {
            log.info("Supplier {} has no email address; '{}' not sent.", po.getSupplierCode(), subject);
            return;
        }
        String link = baseUrl + "/supplier-portal.html";
        mailService.send(email, subject,
                "Dear " + po.getSupplierName() + ",\n\n" + intro + "\n\n" + plainSummary(po) + "\nSupplier portal: " + link
                        + "\n\nChemical Factory purchasing",
                html("Dear " + po.getSupplierName() + ",", intro, po, link, "Open the supplier portal"));
    }

    private void toPurchasing(PurchaseOrderResponse po, String subject, String text) {
        if (purchasingEmail == null || purchasingEmail.isBlank()) {
            log.info("[PURCHASING] {} — {}", subject, text);
            return;
        }
        String link = baseUrl + "/index.html";
        mailService.send(purchasingEmail, subject, text + "\n\n" + plainSummary(po) + "\nOpen: " + link,
                html("Purchasing update", text, po, link, "Open the factory app"));
    }

    // ------------------------------------------------------------------ formatting

    private static String note(String note) {
        return note != null ? " Note: " + note : "";
    }

    private static String plainSummary(PurchaseOrderResponse po) {
        String lines = po.getLines().stream()
                .map(l -> String.format("  %d. %s %s — %s %s @ ₹%s = ₹%s", l.getLineNumber(), l.getProductCode(),
                        l.getProductName(), plain(l.getOrderedQuantity()), l.getUnit(), plain(l.getUnitPrice()),
                        plain(l.getLineAmount())))
                .collect(Collectors.joining("\n"));
        return "Purchase order " + po.getPoNumber() + " (" + po.getStatus() + ")\n"
                + "Delivery by: " + po.getExpectedDeliveryDate() + "\n" + lines + "\nTotal: ₹" + plain(po.getTotalAmount()) + "\n";
    }

    private static String html(String greeting, String intro, PurchaseOrderResponse po, String link, String linkText) {
        String rows = po.getLines().stream()
                .map(l -> "<tr><td style='padding:6px 8px;border-bottom:1px solid #e5e7eb'>" + esc(l.getProductCode()) + " — "
                        + esc(l.getProductName()) + "</td><td style='padding:6px 8px;border-bottom:1px solid #e5e7eb;text-align:right'>"
                        + plain(l.getOrderedQuantity()) + " " + l.getUnit() + "</td><td style='padding:6px 8px;border-bottom:1px solid #e5e7eb;text-align:right'>₹"
                        + plain(l.getUnitPrice()) + "</td><td style='padding:6px 8px;border-bottom:1px solid #e5e7eb;text-align:right'>₹"
                        + plain(l.getLineAmount()) + "</td></tr>")
                .collect(Collectors.joining());
        return "<!DOCTYPE html><html><body style='font-family:-apple-system,Segoe UI,Roboto,sans-serif;color:#111827;background:#f9fafb;padding:24px'>"
                + "<div style='max-width:620px;margin:0 auto;background:#fff;border:1px solid #e5e7eb;border-radius:10px;padding:24px'>"
                + "<p>" + esc(greeting) + "</p><p>" + esc(intro) + "</p>"
                + "<h3 style='margin:20px 0 6px'>Purchase order " + esc(po.getPoNumber()) + " <span style='font-size:12px;color:#6b7280'>("
                + po.getStatus() + ")</span></h3>"
                + "<p style='margin:0 0 10px;color:#374151'>Delivery by: <b>" + po.getExpectedDeliveryDate() + "</b></p>"
                + "<table style='width:100%;border-collapse:collapse;font-size:14px'><tr style='background:#f3f4f6'>"
                + "<th style='text-align:left;padding:6px 8px'>Chemical</th><th style='text-align:right;padding:6px 8px'>Quantity</th>"
                + "<th style='text-align:right;padding:6px 8px'>Price</th><th style='text-align:right;padding:6px 8px'>Amount</th></tr>"
                + rows + "<tr><td colspan='3' style='padding:8px;text-align:right'><b>Total</b></td><td style='padding:8px;text-align:right'><b>₹"
                + plain(po.getTotalAmount()) + "</b></td></tr></table>"
                + "<p style='margin-top:20px'><a href='" + esc(link) + "' style='background:#2563eb;color:#fff;padding:10px 16px;border-radius:6px;text-decoration:none'>"
                + esc(linkText) + "</a></p></div></body></html>";
    }

    private static String esc(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
}
