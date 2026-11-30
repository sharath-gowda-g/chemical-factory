package com.zs.product.model;

import com.zs.common.enums.ProductType;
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

    /** Bought (RAW_MATERIAL), made and sold (FINISHED), or both. */
    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "product_type", nullable = false, length = 20)
    private ProductType productType = ProductType.BOTH;

    /** HSN code printed on GST invoices (4 to 8 digits). */
    @Column(name = "hsn_code", length = 8)
    private String hsnCode;

    /** GST rate in percent: CGST + SGST (half each) within the state, IGST across states. */
    @Builder.Default
    @Column(name = "gst_rate", precision = 5, scale = 2, nullable = false)
    private BigDecimal gstRate = new BigDecimal("18.00");

    /** Reactor conversion cost per unit, treating an unset value as zero. */
    public BigDecimal productionCostOrZero() {
        return productionCost != null ? productionCost : BigDecimal.ZERO;
    }

    /**
     * Raw material cost per unit used when a lot carries no cost of its own, and for shortage
     * replenishment pricing: the configured raw material cost if positive, otherwise the standard
     * cost minus the production cost (never negative), otherwise zero.
     */
    public BigDecimal fallbackRawMaterialCost() {
        if (rawMaterialCost != null && rawMaterialCost.compareTo(BigDecimal.ZERO) > 0) {
            return rawMaterialCost;
        }
        if (standardCost != null) {
            return standardCost.subtract(productionCostOrZero()).max(BigDecimal.ZERO);
        }
        return BigDecimal.ZERO;
    }
}
