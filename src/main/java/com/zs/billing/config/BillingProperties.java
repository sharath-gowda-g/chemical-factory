package com.zs.billing.config;

import com.zs.common.tax.GstStates;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The factory as the seller on its GST invoices ({@code app.billing.*}). The defaults are a
 * <b>dummy</b> Karnataka registration (state code 29) for development; set the real values before
 * issuing invoices for real. They are copied onto each invoice when it is issued.
 *
 * @param sellerName       legal name printed on invoices
 * @param sellerGstin      the factory's GSTIN; its first two digits must be the state code
 * @param sellerStateCode  GST state code of the factory (decides CGST+SGST vs IGST)
 * @param sellerAddress    registered address
 * @param paymentTermsDays days from invoice date to due date
 */
@ConfigurationProperties(prefix = "app.billing")
public record BillingProperties(
        @DefaultValue("Chemical Factory Pvt. Ltd. (DEMO)") String sellerName,
        @DefaultValue("29AAACC1234F1Z5") String sellerGstin,
        @DefaultValue("29") String sellerStateCode,
        @DefaultValue("Plot 12, KIADB Industrial Area, Peenya, Bengaluru, Karnataka 560058") String sellerAddress,
        @DefaultValue("30") int paymentTermsDays
) {

    public BillingProperties {
        if (!GstStates.isValid(sellerStateCode)) {
            throw new IllegalStateException("app.billing.seller-state-code is not a GST state code: " + sellerStateCode);
        }
        if (sellerGstin == null || !sellerGstin.startsWith(sellerStateCode)) {
            throw new IllegalStateException("app.billing.seller-gstin must start with the state code " + sellerStateCode);
        }
        if (paymentTermsDays < 0) {
            throw new IllegalStateException("app.billing.payment-terms-days cannot be negative");
        }
    }
}
