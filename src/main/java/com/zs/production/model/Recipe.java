package com.zs.production.model;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.model.BaseEntity;
import com.zs.product.model.Product;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Bill of materials: the raw materials needed to make {@code outputQuantity} of a finished
 * chemical. One recipe per product; editing it does not change batches already planned (they keep
 * their own copy of the quantities).
 */
@Entity
@Table(name = "recipes")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Recipe extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, unique = true)
    private Product product;

    /** How much finished product the listed quantities make, in the product's unit. */
    @Column(name = "output_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal outputQuantity;

    @Column(name = "notes", length = 500)
    private String notes;

    @OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<RecipeLine> lines = new ArrayList<>();

    /** A new recipe for a product that can be made. */
    public static Recipe forProduct(Product product) {
        if (!product.getProductType().canBeProduced()) {
            throw new BusinessRuleViolationException(product.getCode() + " is a raw material; only FINISHED or BOTH products can have a recipe.");
        }
        return Recipe.builder().product(product).build();
    }

    /**
     * Replaces the output quantity and ingredients, checking that every ingredient may be used in a
     * recipe, is not the product itself, and appears once.
     */
    public void define(BigDecimal output, List<RecipeLine> ingredients, String note) {
        if (output == null || output.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("The recipe's output quantity must be positive.");
        }
        if (ingredients == null || ingredients.isEmpty()) {
            throw new BusinessRuleViolationException("A recipe needs at least one raw material.");
        }
        Set<Long> seen = new HashSet<>();
        for (RecipeLine line : ingredients) {
            Product component = line.getComponent();
            if (component.getId().equals(product.getId())) {
                throw new BusinessRuleViolationException(product.getCode() + " cannot be an ingredient of itself.");
            }
            if (!component.getProductType().canBeIngredient()) {
                throw new BusinessRuleViolationException(component.getCode() + " is a FINISHED product and cannot be an ingredient.");
            }
            if (!seen.add(component.getId())) {
                throw new BusinessRuleViolationException(component.getCode() + " appears more than once in the recipe.");
            }
            if (line.getQuantity() == null || line.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("Quantity of " + component.getCode() + " must be positive.");
            }
        }
        outputQuantity = output;
        notes = note == null || note.isBlank() ? null : note.trim();
        lines.clear();
        int n = 1;
        for (RecipeLine line : ingredients) {
            line.attachTo(this, n++);
            lines.add(line);
        }
    }

    /** Quantity of an ingredient needed to make {@code quantity} of the product (recipe scaled). */
    public BigDecimal scale(RecipeLine line, BigDecimal quantity) {
        return line.getQuantity().multiply(quantity).divide(outputQuantity, 4, RoundingMode.HALF_UP);
    }
}
