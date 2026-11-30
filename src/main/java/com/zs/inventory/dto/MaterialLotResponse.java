package com.zs.inventory.dto;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MaterialLotResponse {

    private Long id;
    private String lotNumber;
    private String productCode;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    private UnitOfMeasure unit;
    private LotStatus status;
    private String location;
    private LocalDateTime createdAt;
    private Long purchaseOrderLineId;
    private String poNumber;
    /** Set for lots made in the factory. */
    private Long productionBatchId;
    private LocalDate manufacturingDate;
    private LocalDate expiryDate;
}
