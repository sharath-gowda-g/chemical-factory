package com.zs.common.enums;

/** Life cycle of a GST invoice: ISSUED -> PARTIALLY_PAID -> PAID, or ISSUED -> CANCELLED (only before any payment). */
public enum InvoiceStatus {
    ISSUED, PARTIALLY_PAID, PAID, CANCELLED
}
