package com.zs.sales.event;

/**
 * Published (synchronously, inside the cancellation transaction) when a sales order is cancelled,
 * so other modules can release what they reserved for it.
 *
 * @param salesOrderId the cancelled order's id
 * @param orderNumber  the cancelled order's number
 * @param reason       why it was cancelled
 */
public record SalesOrderCancelledEvent(Long salesOrderId, String orderNumber, String reason) {
}
