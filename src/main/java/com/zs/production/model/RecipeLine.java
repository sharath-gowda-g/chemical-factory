package com.zs.production.model;

import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One raw material in a recipe: how much of it the recipe's output quantity needs. */
@Entity
@Table(name = "recipe_lines")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecipeLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "component_product_id", nullable = false)
    private Product component;

    /** In the component's own unit of measure. */
    @Column(name = "quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal quantity;

    void attachTo(Recipe recipe, int number) {
        this.recipe = recipe;
        this.lineNumber = number;
    }
}
