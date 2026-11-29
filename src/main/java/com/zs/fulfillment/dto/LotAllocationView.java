package com.zs.fulfillment.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Which sales order line consumed how much of a lot, at what cost. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LotAllocationView {
    private Long id;
    private Long salesOrderId;
    private String salesOrderNumber;
    private Long salesOrderLineId;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    private LocalDateTime allocatedAt;
}
