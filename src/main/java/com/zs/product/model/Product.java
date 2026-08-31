package com.zs.product.model;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "products")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class Product extends BaseEntity {

    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "unit_of_measure", nullable = false, length = 30)
    private UnitOfMeasure unitOfMeasure = UnitOfMeasure.LITER;

    @Builder.Default
    @Column(name = "raw_material_cost", precision = 15, scale = 4)
    private BigDecimal rawMaterialCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "production_cost", precision = 15, scale = 4)
    private BigDecimal productionCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "standard_cost", precision = 15, scale = 4)
    private BigDecimal standardCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "benchmark_selling_price", precision = 15, scale = 4)
    private BigDecimal benchmarkSellingPrice = BigDecimal.ZERO;

    @Column(name = "raw_materials_description", length = 255)
    private String rawMaterialsDescription;

    @Builder.Default
    @Column(name = "safety_stock_quantity", precision = 15, scale = 4)
    private BigDecimal safetyStockQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
