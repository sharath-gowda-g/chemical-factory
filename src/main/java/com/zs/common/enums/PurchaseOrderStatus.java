package com.zs.common.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Life cycle of a purchase order:
 * <pre>
 *   SENT -> ACCEPTED -> SHIPPED -> PARTIALLY_RECEIVED -> RECEIVED
 *   SENT -> REJECTED                (the supplier declines)
 *   SENT | ACCEPTED -> CANCELLED    (the factory withdraws it before anything ships)
 * </pre>
 */
public enum PurchaseOrderStatus {
    /** Placed with the supplier, waiting for the supplier to accept or reject it. */
    SENT,
    /** The supplier confirmed it, with a delivery date. */
    ACCEPTED,
    /** The supplier declined it. */
    REJECTED,
    /** The supplier dispatched the goods. */
    SHIPPED,
    /** Some goods have arrived; the rest is still expected. */
    PARTIALLY_RECEIVED,
    /** Everything ordered has arrived. */
    RECEIVED,
    /** Withdrawn by the factory. */
    CANCELLED;

    /** Orders whose undelivered quantity is still expected (counted as "on order" when sourcing). */
    public static final Set<PurchaseOrderStatus> OPEN = EnumSet.of(SENT, ACCEPTED, SHIPPED, PARTIALLY_RECEIVED);

    /** Orders against which goods can be received. */
    public static final Set<PurchaseOrderStatus> RECEIVABLE = EnumSet.of(ACCEPTED, SHIPPED, PARTIALLY_RECEIVED);
}
