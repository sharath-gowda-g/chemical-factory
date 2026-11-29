package com.zs.procurement.event;

/**
 * Something happened to a purchase order that people outside the factory (or the purchasing team)
 * should hear about. Published inside the transaction; listeners that send email run only after it
 * commits, so nobody is told about a change that was rolled back.
 */
public record PurchaseOrderEvent(Long purchaseOrderId, Type type, String detail) {

    public PurchaseOrderEvent(Long purchaseOrderId, Type type) {
        this(purchaseOrderId, type, null);
    }

    public enum Type {
        /** Placed with the supplier (manual or automatic). */
        PLACED,
        /** The supplier accepted it. */
        ACCEPTED,
        /** The supplier declined it. */
        REJECTED,
        /** The supplier dispatched the goods. */
        SHIPPED,
        /** The factory withdrew it. */
        CANCELLED,
        /** After a rejection the quantity was re-ordered elsewhere; {@code detail} says how. */
        RESOURCED
    }
}
