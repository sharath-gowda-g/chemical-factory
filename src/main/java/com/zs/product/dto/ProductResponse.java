package com.zs.product.dto;

import com.zs.common.enums.ProductType;
import com.zs.common.enums.UnitOfMeasure;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductResponse {

    private Long id;
    private String code;
    private String name;
    private UnitOfMeasure unitOfMeasure;
    private BigDecimal safetyStockQuantity;
    private BigDecimal rawMaterialCost;
    private BigDecimal productionCost;
    private BigDecimal standardCost;
    private BigDecimal benchmarkSellingPrice;
    private String rawMaterialsDescription;
    private ProductType productType;
    private String hsnCode;
    private BigDecimal gstRate;
    private BigDecimal availableStock;
    private BigDecimal quarantineStock;
    private BigDecimal totalStock;
    private Boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
