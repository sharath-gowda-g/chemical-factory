package com.zs.supplier.model;

import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One entry of a supplier's catalog: a chemical the supplier can supply, its price per unit
 * and the maximum quantity it can supply in a single purchase order.
 */
@Entity
@Table(name = "supplier_products",
        uniqueConstraints = @UniqueConstraint(name = "uk_supplier_products_supplier_product",
                columnNames = {"supplier_id", "product_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SupplierProduct extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** Price per unit of the product's unit of measure (INR). */
    @Column(name = "unit_price", nullable = false, precision = 15, scale = 4)
    private BigDecimal unitPrice;

    /** Maximum quantity this supplier can supply in one purchase order. */
    @Column(name = "max_supply_quantity", nullable = false, precision = 15, scale = 4)
    private BigDecimal maxSupplyQuantity;
}
