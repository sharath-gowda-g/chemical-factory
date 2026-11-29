package com.zs.procurement.dto;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchaseOrderResponse {

    private Long id;
    private String poNumber;
    private String supplierCode;
    /** Legacy single-product fields: set only when the order has exactly one line. */
    private String productCode;
    private String productName;
    private BigDecimal orderedQuantity;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private PurchaseOrderStatus status;
    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;
    private String currency;
    private String notes;
    private LocalDateTime createdAt;
    private String cancellationReason;

    /** Number of lines (chemicals) on the order. */
    private Integer lineCount;
    private List<Line> lines;

    /** One chemical on the purchase order. */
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
        private BigDecimal receivedQuantity;
        private UnitOfMeasure unit;
        private BigDecimal unitPrice;
        private BigDecimal lineAmount;
        private Boolean fullyReceived;
    }
}
