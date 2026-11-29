package com.zs.sales.event;

/**
 * Published (synchronously, inside the dispatch transaction) when a sales order has been delivered.
 * Lets other modules react, e.g. procurement closing the order's material requirements, without
 * the sales module depending on them.
 *
 * @param salesOrderId the delivered order's id
 * @param orderNumber  the delivered order's number
 */
public record SalesOrderDeliveredEvent(Long salesOrderId, String orderNumber) {
}
