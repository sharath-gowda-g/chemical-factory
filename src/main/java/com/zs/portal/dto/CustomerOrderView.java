package com.zs.portal.dto;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.model.SalesOrder;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * An order as the customer sees it: what was ordered, at what price, and its status. Deliberately
 * has no cost, margin or profit fields, which are internal to the factory.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerOrderView {

    private Long id;
    private String orderNumber;
    private String customerCode;
    private SalesOrderStatus status;
    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;
    private BigDecimal totalAmount;
    private String cancellationReason;
    private List<Line> lines;

    /** Legacy single-product fields: set only when the order has exactly one line. */
    private String productCode;
    private String productName;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Line {
        private Integer lineNumber;
        private String productCode;
        private String productName;
        private BigDecimal orderedQuantity;
        private UnitOfMeasure unit;
        private BigDecimal unitPrice;
        private BigDecimal lineAmount;
    }

    public static CustomerOrderView from(SalesOrder order) {
        List<Line> lines = order.getLines().stream().map(l -> Line.builder()
                .lineNumber(l.getLineNumber())
                .productCode(l.getProduct().getCode())
                .productName(l.getProduct().getName())
                .orderedQuantity(l.getOrderedQuantity())
                .unit(l.getUnit())
                .unitPrice(l.getUnitPrice())
                .lineAmount(l.getLineAmount())
                .build()).toList();
        return withLegacy(CustomerOrderView.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .status(order.getStatus())
                .orderDate(order.getOrderDate())
                .expectedDeliveryDate(order.getExpectedDeliveryDate())
                .totalAmount(order.getTotalAmount())
                .cancellationReason(order.getCancellationReason())
                .lines(lines), lines);
    }

    public static CustomerOrderView from(SalesOrderResponse order, LocalDate orderDate, LocalDate expectedDeliveryDate) {
        List<Line> lines = order.getLines().stream().map(l -> Line.builder()
                .lineNumber(l.getLineNumber())
                .productCode(l.getProductCode())
                .productName(l.getProductName())
                .orderedQuantity(l.getOrderedQuantity())
                .unit(l.getUnit())
                .unitPrice(l.getUnitPrice())
                .lineAmount(l.getLineAmount())
                .build()).toList();
        return withLegacy(CustomerOrderView.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomerCode())
                .status(order.getStatus())
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .totalAmount(order.getTotalAmount())
                .cancellationReason(order.getCancellationReason())
                .lines(lines), lines);
    }

    private static CustomerOrderView withLegacy(CustomerOrderViewBuilder builder, List<Line> lines) {
        if (lines.size() == 1) {
            Line only = lines.get(0);
            builder.productCode(only.getProductCode())
                    .productName(only.getProductName())
                    .orderedQuantity(only.getOrderedQuantity())
                    .unit(only.getUnit())
                    .unitPrice(only.getUnitPrice());
        }
        return builder.build();
    }
}
