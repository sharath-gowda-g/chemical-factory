package com.zs.procurement.model;

import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "material_requirements")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class MaterialRequirement extends BaseEntity {

    @Column(name = "requirement_number", nullable = false, unique = true, length = 50)
    private String requirementNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_order_id")
    private SalesOrder salesOrder;

    @Column(name = "required_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal requiredQuantity;

    @Builder.Default
    @Column(name = "current_stock_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal currentStockQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "reserved_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal reservedQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "shortage_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal shortageQuantity = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit", nullable = false, length = 30)
    private UnitOfMeasure unit;

    @Column(name = "required_by_date", nullable = false)
    private LocalDate requiredByDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private RequirementStatus status;

    @Column(name = "notes", length = 500)
    private String notes;
}
