package com.zs.supplier.dto;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.supplier.model.SupplierProduct;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A supplier catalog entry: who supplies which chemical, at what price, up to what quantity.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierProductResponse {

    private Long id;
    private Long supplierId;
    private String supplierCode;
    private String supplierName;
    private BigDecimal distanceKm;
    private Long productId;
    private String productCode;
    private String productName;
    private UnitOfMeasure unit;
    private BigDecimal unitPrice;
    private BigDecimal maxSupplyQuantity;
    private LocalDateTime updatedAt;

    public static SupplierProductResponse from(SupplierProduct sp) {
        return SupplierProductResponse.builder()
                .id(sp.getId())
                .supplierId(sp.getSupplier().getId())
                .supplierCode(sp.getSupplier().getSupplierCode())
                .supplierName(sp.getSupplier().getName())
                .distanceKm(sp.getSupplier().getDistanceKm())
                .productId(sp.getProduct().getId())
                .productCode(sp.getProduct().getCode())
                .productName(sp.getProduct().getName())
                .unit(sp.getProduct().getUnitOfMeasure())
                .unitPrice(sp.getUnitPrice())
                .maxSupplyQuantity(sp.getMaxSupplyQuantity())
                .updatedAt(sp.getUpdatedAt() != null ? sp.getUpdatedAt() : sp.getCreatedAt())
                .build();
    }
}
