package com.zs.sales.dto;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SalesOrderResponse {

    private Long id;
    private String orderNumber;
    private String customerCode;
    private SalesOrderStatus status;
    private LocalDateTime createdAt;
    private String cancellationReason;

    /** Order totals across all lines (projected while open, realized once delivered). */
    private BigDecimal totalAmount;
    private BigDecimal totalCost;
    private BigDecimal grossProfit;
    private BigDecimal profitMarginPercentage;

    /** Number of lines (chemicals) on the order. */
    private Integer lineCount;
    private List<Line> lines;

    /** Legacy single-product fields: set only when the order has exactly one line. */
    private String productCode;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal unitCost;

    /**
     * Result of automatic supplier sourcing when the order was placed by factory staff
     * (purchase orders placed, or the shortage no supplier could cover). Null otherwise; never
     * shown to customers.
     */
    private String procurementMessage;

    /** Purchase orders placed automatically for this order's shortage (staff view only). */
    private List<String> autoPurchaseOrderNumbers;
    /** Production batches planned for products made in the factory (staff orders only). */
    private List<String> productionBatchNumbers;

    /** One chemical on the order. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Line {
        private Long id;
        private Integer lineNumber;
        private Long productId;
        private String productCode;
        private String productName;
        private BigDecimal orderedQuantity;
        private UnitOfMeasure unit;
        private BigDecimal unitPrice;
        private BigDecimal lineAmount;
        private BigDecimal unitCost;
        private BigDecimal lineCost;
        private BigDecimal grossProfit;
    }
}
