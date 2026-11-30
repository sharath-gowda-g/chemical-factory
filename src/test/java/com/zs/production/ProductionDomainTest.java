package com.zs.production;

import com.zs.common.enums.ProductType;
import com.zs.common.enums.ProductionBatchStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.product.model.Product;
import com.zs.production.model.ProductionBatch;
import com.zs.production.model.ProductionBatchComponent;
import com.zs.production.model.Recipe;
import com.zs.production.model.RecipeLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Recipe and production batch rules (no Spring, no database). */
class ProductionDomainTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 1, 9, 0);
    private Product cleaner;
    private Product acid;
    private Product water;

    @BeforeEach
    void setUp() {
        cleaner = product(1L, "CLEANER", ProductType.FINISHED, UnitOfMeasure.LITER);
        acid = product(2L, "ACID", ProductType.RAW_MATERIAL, UnitOfMeasure.LITER);
        water = product(3L, "WATER", ProductType.BOTH, UnitOfMeasure.LITER);
    }

    private static Product product(long id, String code, ProductType type, UnitOfMeasure unit) {
        Product p = Product.builder().code(code).name(code).productType(type).unitOfMeasure(unit).isActive(true).build();
        p.setId(id);
        return p;
    }

    private static RecipeLine line(Product component, String qty) {
        return RecipeLine.builder().component(component).quantity(new BigDecimal(qty)).build();
    }

    private Recipe recipe() {
        Recipe recipe = Recipe.forProduct(cleaner);
        recipe.define(new BigDecimal("100"), List.of(line(acid, "40"), line(water, "60")), null);
        return recipe;
    }

    @Test
    @DisplayName("Only made products get recipes; ingredients must be raw materials, not the product itself, listed once")
    void recipeRules() {
        assertThatThrownBy(() -> Recipe.forProduct(acid)).hasMessageContaining("raw material");
        Recipe recipe = Recipe.forProduct(cleaner);
        assertThatThrownBy(() -> recipe.define(BigDecimal.TEN, List.of(line(cleaner, "1")), null)).hasMessageContaining("itself");
        Product otherFinished = product(9L, "PAINT", ProductType.FINISHED, UnitOfMeasure.LITER);
        assertThatThrownBy(() -> recipe.define(BigDecimal.TEN, List.of(line(otherFinished, "1")), null))
                .hasMessageContaining("cannot be an ingredient");
        assertThatThrownBy(() -> recipe.define(BigDecimal.TEN, List.of(line(acid, "1"), line(acid, "2")), null))
                .hasMessageContaining("more than once");
        assertThatThrownBy(() -> recipe.define(BigDecimal.ZERO, List.of(line(acid, "1")), null))
                .hasMessageContaining("output quantity must be positive");
        assertThatThrownBy(() -> recipe.define(BigDecimal.TEN, List.of(), null)).hasMessageContaining("at least one");
    }

    @Test
    @DisplayName("Planning copies the recipe scaled to the batch")
    void planScalesRecipe() {
        ProductionBatch batch = ProductionBatch.plan("PB-1", recipe(), new BigDecimal("250"), LocalDate.now(), 7L, null);
        assertThat(batch.getStatus()).isEqualTo(ProductionBatchStatus.PLANNED);
        assertThat(batch.getComponents()).extracting(ProductionBatchComponent::getRequiredQuantity)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("100"), new BigDecimal("150"));
        assertThat(batch.getSourceSalesOrderId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Complete: cost from issued lots + conversion, yield and waste; then nothing more can happen")
    void completeCostsYieldWaste() {
        ProductionBatch batch = ProductionBatch.plan("PB-1", recipe(), new BigDecimal("100"), LocalDate.now(), null, null);
        assertThatThrownBy(() -> batch.complete(BigDecimal.TEN, BigDecimal.ONE, NOW)).hasMessageContaining("only a IN_PROGRESS");
        batch.start(NOW);
        batch.recordIssue(batch.getComponents().get(0), 11L, new BigDecimal("40"), new BigDecimal("10"));   // 400
        batch.recordIssue(batch.getComponents().get(1), 12L, new BigDecimal("60"), new BigDecimal("1"));    // 60
        batch.complete(new BigDecimal("92"), new BigDecimal("2"), NOW);

        assertThat(batch.getStatus()).isEqualTo(ProductionBatchStatus.COMPLETED);
        assertThat(batch.getMaterialCost()).isEqualByComparingTo("460.00");
        assertThat(batch.getConversionCost()).isEqualByComparingTo("184.00");   // 92 x 2
        assertThat(batch.getUnitCost()).isEqualByComparingTo("7.0000");        // 644 / 92
        assertThat(batch.getYieldPercent()).isEqualByComparingTo("92.00");
        assertThat(batch.getWasteQuantity()).isEqualByComparingTo("8");
        assertThat(batch.getComponents().get(0).getIssuedQuantity()).isEqualByComparingTo("40");
        assertThatThrownBy(() -> batch.cancel("late")).isInstanceOf(BusinessRuleViolationException.class);
        batch.attachOutputLot(99L);
        assertThat(batch.getOutputLotId()).isEqualTo(99L);
    }

    @Test
    @DisplayName("Output 0 marks the batch FAILED: no unit cost, everything is waste")
    void failedBatch() {
        ProductionBatch batch = ProductionBatch.plan("PB-2", recipe(), new BigDecimal("50"), LocalDate.now(), null, null);
        batch.start(NOW);
        batch.complete(BigDecimal.ZERO, BigDecimal.ONE, NOW);
        assertThat(batch.getStatus()).isEqualTo(ProductionBatchStatus.FAILED);
        assertThat(batch.getUnitCost()).isNull();
        assertThat(batch.getWasteQuantity()).isEqualByComparingTo("50");
        assertThatThrownBy(() -> batch.attachOutputLot(1L)).hasMessageContaining("Only a completed batch");
    }

    @Test
    @DisplayName("Only a planned batch can be cancelled, with a reason")
    void cancel() {
        ProductionBatch batch = ProductionBatch.plan("PB-3", recipe(), BigDecimal.TEN, LocalDate.now(), null, null);
        assertThatThrownBy(() -> batch.cancel(" ")).hasMessageContaining("reason is required");
        batch.cancel("Order withdrawn");
        assertThat(batch.getStatus()).isEqualTo(ProductionBatchStatus.CANCELLED);
        assertThatThrownBy(() -> batch.start(NOW)).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    @DisplayName("Product types decide what can be sold, bought, made and used as an ingredient")
    void productTypes() {
        assertThat(ProductType.RAW_MATERIAL.canBeSold()).isFalse();
        assertThat(ProductType.FINISHED.canBePurchased()).isFalse();
        assertThat(ProductType.BOTH.canBeSold()).isTrue();
        assertThat(ProductType.BOTH.canBePurchased()).isTrue();
    }
}
