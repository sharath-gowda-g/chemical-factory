package com.zs.production.model;

import com.zs.common.enums.ProductionBatchStatus;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One production run of a finished chemical.
 * <pre>
 *   PLANNED -> IN_PROGRESS -> COMPLETED (output lot made) | FAILED (nothing usable)
 *   PLANNED -> CANCELLED
 * </pre>
 * Costs: material cost = what the issued lots cost; conversion cost = the product's production cost
 * per unit x actual output; unit cost = (material + conversion) / actual output.
 */
@Entity
@Table(name = "production_batches")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductionBatch extends BaseEntity {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Column(name = "batch_number", nullable = false, unique = true, length = 30)
    private String batchNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "planned_quantity", precision = 15, scale = 4, nullable = false)
    private BigDecimal plannedQuantity;

    @Column(name = "actual_quantity", precision = 15, scale = 4)
    private BigDecimal actualQuantity;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 20)
    private ProductionBatchStatus status = ProductionBatchStatus.PLANNED;

    @Column(name = "planned_date", nullable = false)
    private LocalDate plannedDate;

    /** The sales order this batch was planned for (null when planned by hand). */
    @Column(name = "source_sales_order_id")
    private Long sourceSalesOrderId;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "material_cost", precision = 15, scale = 2)
    private BigDecimal materialCost;

    @Column(name = "conversion_cost", precision = 15, scale = 2)
    private BigDecimal conversionCost;

    @Column(name = "unit_cost", precision = 15, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "yield_percent", precision = 7, scale = 2)
    private BigDecimal yieldPercent;

    /** Planned output not obtained (planned - actual, never negative). */
    @Column(name = "waste_quantity", precision = 15, scale = 4)
    private BigDecimal wasteQuantity;

    @Column(name = "output_lot_id")
    private Long outputLotId;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @OneToMany(mappedBy = "batch", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Builder.Default
    private List<ProductionBatchComponent> components = new ArrayList<>();

    @OneToMany(mappedBy = "batch", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<ProductionLotIssue> issues = new ArrayList<>();

    /** Plans a batch from a recipe; the scaled ingredient quantities are copied onto the batch. */
    public static ProductionBatch plan(String batchNumber, Recipe recipe, BigDecimal quantity, LocalDate plannedDate,
                                       Long sourceSalesOrderId, String notes) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("The batch quantity must be positive.");
        }
        if (!Boolean.TRUE.equals(recipe.getProduct().getIsActive())) {
            throw new BusinessRuleViolationException(recipe.getProduct().getCode() + " is inactive.");
        }
        ProductionBatch batch = ProductionBatch.builder()
                .batchNumber(batchNumber)
                .product(recipe.getProduct())
                .plannedQuantity(quantity)
                .plannedDate(plannedDate)
                .sourceSalesOrderId(sourceSalesOrderId)
                .notes(notes == null || notes.isBlank() ? null : notes.trim())
                .build();
        int n = 1;
        for (RecipeLine line : recipe.getLines()) {
            ProductionBatchComponent component = ProductionBatchComponent.builder()
                    .component(line.getComponent())
                    .requiredQuantity(recipe.scale(line, quantity))
                    .build();
            component.attachTo(batch, n++);
            batch.components.add(component);
        }
        return batch;
    }

    /** Production begins: raw materials are issued (see {@link #recordIssue}). */
    public void start(LocalDateTime now) {
        requireStatus(ProductionBatchStatus.PLANNED, "started");
        status = ProductionBatchStatus.IN_PROGRESS;
        startedAt = now;
    }

    /** Records raw material taken from one lot for this batch. */
    public void recordIssue(ProductionBatchComponent component, Long lotId, BigDecimal quantity, BigDecimal lotUnitCost) {
        requireStatus(ProductionBatchStatus.IN_PROGRESS, "issued material");
        if (!components.contains(component)) {
            throw new BusinessRuleViolationException("That material is not part of batch " + batchNumber + ".");
        }
        component.addIssued(quantity);
        ProductionLotIssue issue = ProductionLotIssue.builder().materialLotId(lotId).quantity(quantity).unitCost(lotUnitCost).build();
        issue.attachTo(this);
        issues.add(issue);
    }

    /**
     * Production finished with {@code actual} output (0 = nothing usable: FAILED). Works out cost,
     * yield and waste.
     *
     * @param conversionCostPerUnit labour, energy and overhead per unit of output
     */
    public void complete(BigDecimal actual, BigDecimal conversionCostPerUnit, LocalDateTime now) {
        requireStatus(ProductionBatchStatus.IN_PROGRESS, "completed");
        if (actual == null || actual.signum() < 0) {
            throw new BusinessRuleViolationException("The actual output cannot be negative.");
        }
        actualQuantity = actual;
        completedAt = now;
        materialCost = issues.stream().map(i -> i.getQuantity().multiply(i.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal perUnit = conversionCostPerUnit != null ? conversionCostPerUnit : BigDecimal.ZERO;
        conversionCost = perUnit.multiply(actual).setScale(2, RoundingMode.HALF_UP);
        yieldPercent = actual.multiply(HUNDRED).divide(plannedQuantity, 2, RoundingMode.HALF_UP);
        wasteQuantity = plannedQuantity.subtract(actual).max(BigDecimal.ZERO);
        if (actual.signum() == 0) {
            status = ProductionBatchStatus.FAILED;
            unitCost = null;
        } else {
            status = ProductionBatchStatus.COMPLETED;
            unitCost = materialCost.add(conversionCost).divide(actual, 4, RoundingMode.HALF_UP);
        }
    }

    /** Links the lot that holds this batch's output. */
    public void attachOutputLot(Long lotId) {
        if (status != ProductionBatchStatus.COMPLETED) {
            throw new BusinessRuleViolationException("Only a completed batch has an output lot.");
        }
        outputLotId = lotId;
    }

    /** Cancels a batch that has not started. */
    public void cancel(String reason) {
        requireStatus(ProductionBatchStatus.PLANNED, "cancelled");
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("A cancellation reason is required.");
        }
        status = ProductionBatchStatus.CANCELLED;
        cancellationReason = reason.trim();
    }

    private void requireStatus(ProductionBatchStatus required, String action) {
        if (status != required) {
            throw new BusinessRuleViolationException("Batch " + batchNumber + " is " + status + "; only a " + required
                    + " batch can be " + action + ".");
        }
    }
}
