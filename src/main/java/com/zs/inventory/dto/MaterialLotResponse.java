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
    private String supplierLotNumber;
    private Long productId;
    private String productCode;
    private String productName;
    private BigDecimal quantity;
    private UnitOfMeasure unit;
    private LotStatus status;
    private String location;
    private LocalDate manufacturingDate;
    private LocalDate expiryDate;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
