package com.zs.costing.dto;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Profit and loss analysis for a specific customer sales order.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderProfitAnalysisResponse {

    private Long salesOrderId;
    private String orderNumber;
    private String customerCode;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private BigDecimal orderedQuantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private BigDecimal unitCost;
    private BigDecimal totalCost;
    private BigDecimal grossProfit;
    private BigDecimal profitMarginPercentage;
    private SalesOrderStatus status;
    private LocalDateTime createdAt;

    private ProfitCalculationResponse costBreakdown;
}
