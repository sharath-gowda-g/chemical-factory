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
    private String productCode;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private BigDecimal unitCost;
    private BigDecimal totalCost;

    /**
     * Result of automatic supplier sourcing when the order was placed by factory staff
     * (purchase orders placed, or the shortage no supplier could cover). Null otherwise; never
     * shown to customers.
     */
    private String procurementMessage;

    /** Purchase orders placed automatically for this order's shortage (staff view only). */
    private List<String> autoPurchaseOrderNumbers;
    private BigDecimal grossProfit;
    private BigDecimal profitMarginPercentage;
    private SalesOrderStatus status;
    private LocalDateTime createdAt;
    private String cancellationReason;
}
