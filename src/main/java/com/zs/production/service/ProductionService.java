package com.zs.production.service;

import com.zs.audit.Audited;
import com.zs.common.enums.ProductionBatchStatus;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.LotAllocation;
import com.zs.production.dto.CompleteBatchRequest;
import com.zs.production.dto.PlanBatchRequest;
import com.zs.production.dto.ProductionBatchResponse;
import com.zs.production.model.ProductionBatch;
import com.zs.production.model.ProductionBatchComponent;
import com.zs.production.model.ProductionLotIssue;
import com.zs.production.model.Recipe;
import com.zs.production.repository.ProductionBatchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * Production batches: make a finished chemical from its recipe.
 * <ol>
 *   <li><b>Plan</b>: the recipe is scaled to the batch and copied onto it.</li>
 *   <li><b>Start</b>: every raw material is issued from released, unexpired lots (earliest expiry
 *       first); all or nothing, so a batch never starts half-supplied. Each lot used is recorded.</li>
 *   <li><b>Complete</b>: the actual output becomes a QUARANTINE lot (it must pass QC before it can
 *       be dispatched), costed from the lots issued plus conversion cost. Output 0 = FAILED.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProductionService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");
    /** Batches whose output is still to come. */
    private static final EnumSet<ProductionBatchStatus> UPCOMING = EnumSet.of(ProductionBatchStatus.PLANNED, ProductionBatchStatus.IN_PROGRESS);

    private final ProductionBatchRepository batchRepository;
    private final RecipeService recipeService;
    private final InventoryStockService inventoryStockService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<ProductionBatchResponse> getBatches(ProductionBatchStatus status) {
        List<ProductionBatch> batches = status != null ? batchRepository.findByStatus(status, NEWEST_FIRST) : batchRepository.findAll(NEWEST_FIRST);
        return batches.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ProductionBatchResponse getBatch(Long id) {
        return toResponse(getEntity(id));
    }

    /** Plans a batch by hand. */
    @Transactional
    @Audited(action = "PRODUCTION_PLANNED", entityType = "ProductionBatch",
            details = "#result.batchNumber + ': ' + #result.plannedQuantity + ' ' + #result.unit + ' ' + #result.productCode")
    public ProductionBatchResponse planBatch(PlanBatchRequest request) {
        return toResponse(plan(request.getProductId(), request.getQuantity(),
                request.getPlannedDate() != null ? request.getPlannedDate() : today(), null, request.getNotes()));
    }

    /**
     * Issues the raw materials and starts production.
     *
     * @throws BusinessRuleViolationException if the batch is not PLANNED or any raw material is short (nothing is issued)
     */
    @Transactional
    @Audited(action = "PRODUCTION_STARTED", entityType = "ProductionBatch",
            details = "#result.batchNumber + ': ' + #result.issues.size() + ' lot(s) issued, material ₹' + #result.materialCost")
    public ProductionBatchResponse startBatch(Long id) {
        ProductionBatch batch = getForUpdate(id);
        if (batch.getStatus() != ProductionBatchStatus.PLANNED) {
            batch.start(now()); // throws with the reason
        }
        List<String> shortages = new ArrayList<>();
        for (ProductionBatchComponent c : batch.getComponents()) {
            BigDecimal available = inventoryStockService.getStockLevel(c.getComponent().getId()).released();
            if (available.compareTo(c.getRequiredQuantity()) < 0) {
                shortages.add(String.format("%s: need %s, have %s %s", c.getComponent().getCode(), plain(c.getRequiredQuantity()),
                        plain(available), c.getComponent().getUnitOfMeasure()));
            }
        }
        if (!shortages.isEmpty()) {
            throw new BusinessRuleViolationException("Cannot start " + batch.getBatchNumber() + ", raw material short: "
                    + String.join("; ", shortages) + ".");
        }
        batch.start(now());
        // Lock and issue in product-id order so concurrent batches can never deadlock.
        List<ProductionBatchComponent> ordered = batch.getComponents().stream()
                .sorted(Comparator.comparing(c -> c.getComponent().getId())).toList();
        for (ProductionBatchComponent c : ordered) {
            for (LotAllocation taken : inventoryStockService.issueToProduction(c.getComponent().getId(), c.getRequiredQuantity(),
                    batch.getId(), batch.getBatchNumber())) {
                MaterialLot lot = taken.lot();
                batch.recordIssue(c, lot.getId(), taken.quantity(),
                        lot.resolveRawMaterialUnitCost(lot.getProduct().fallbackRawMaterialCost()));
            }
        }
        ProductionBatch saved = batchRepository.save(batch);
        // Material cost so far (shown while in progress).
        return toResponse(saved);
    }

    /**
     * Records the actual output. A positive output becomes a new QUARANTINE lot; 0 marks the batch FAILED.
     */
    @Transactional
    @Audited(action = "PRODUCTION_COMPLETED", entityType = "ProductionBatch",
            details = "#result.batchNumber + ' ' + #result.status + ': ' + #result.actualQuantity + ' of ' + #result.plannedQuantity"
                    + " + ' (yield ' + #result.yieldPercent + '%)'")
    public ProductionBatchResponse completeBatch(Long id, CompleteBatchRequest request) {
        ProductionBatch batch = getForUpdate(id);
        batch.complete(request.getActualQuantity(), batch.getProduct().getProductionCost(), now());
        if (batch.getStatus() == ProductionBatchStatus.COMPLETED) {
            String lotNumber = "LOT-" + batch.getProduct().getCode().replace(" ", "-") + "-" + batch.getBatchNumber();
            MaterialLot lot = inventoryStockService.receiveProducedLot(MaterialLot.produce(lotNumber, batch.getProduct(),
                    batch.getId(), batch.getActualQuantity(), batch.getUnitCost(), today(), request.getExpiryDate()), batch.getBatchNumber());
            batch.attachOutputLot(lot.getId());
        }
        log.info("Batch {} {}: {} of {} (yield {}%)", batch.getBatchNumber(), batch.getStatus(), batch.getActualQuantity(),
                batch.getPlannedQuantity(), batch.getYieldPercent());
        return toResponse(batchRepository.save(batch));
    }

    @Transactional
    @Audited(action = "PRODUCTION_CANCELLED", entityType = "ProductionBatch", details = "#result.batchNumber + ': ' + #reason")
    public ProductionBatchResponse cancelBatch(Long id, String reason) {
        ProductionBatch batch = getForUpdate(id);
        batch.cancel(reason);
        return toResponse(batchRepository.save(batch));
    }

    // ------------------------------------------------------------------ module API for planning

    /** Finished output still to come from planned and running batches (counts as supply). */
    @Transactional(readOnly = true)
    public BigDecimal getUpcomingOutput(Long productId) {
        return batchRepository.sumPlannedOutput(productId, UPCOMING);
    }

    /** Raw material planned batches will still need (counts as demand). */
    @Transactional(readOnly = true)
    public BigDecimal getPlannedMaterialDemand(Long productId) {
        return batchRepository.sumOutstandingComponentDemand(productId, EnumSet.of(ProductionBatchStatus.PLANNED));
    }

    /** Ingredient product ids of a product's recipe (empty when it has none). */
    @Transactional(readOnly = true)
    public List<Long> getIngredientIds(Long productId) {
        if (!recipeService.hasRecipe(productId)) {
            return List.of();
        }
        return recipeService.getRecipeEntity(productId).getLines().stream().map(l -> l.getComponent().getId()).toList();
    }

    @Transactional(readOnly = true)
    public boolean canMake(Long productId) {
        return recipeService.hasRecipe(productId);
    }

    /** Plans a batch to cover a sales order's shortage of a finished product; returns its number. */
    @Transactional
    @Audited(action = "PRODUCTION_PLANNED", entityType = "ProductionBatch",
            details = "#result + ': ' + #quantity + ' for sales order #' + #salesOrderId")
    public String planForSalesOrder(Long productId, BigDecimal quantity, Long salesOrderId) {
        return plan(productId, quantity, today(), salesOrderId, "Planned automatically for a sales order shortage.").getBatchNumber();
    }

    // ------------------------------------------------------------------ internals

    private ProductionBatch plan(Long productId, BigDecimal quantity, LocalDate plannedDate, Long salesOrderId, String notes) {
        Recipe recipe = recipeService.getRecipeEntity(productId);
        String number = String.format("PB-%d-%06d", today().getYear(), batchRepository.nextBatchNumberSequence());
        return batchRepository.save(ProductionBatch.plan(number, recipe, quantity, plannedDate, salesOrderId, notes));
    }

    private ProductionBatch getEntity(Long id) {
        return batchRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("ProductionBatch", "id", id));
    }

    private ProductionBatch getForUpdate(Long id) {
        return batchRepository.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("ProductionBatch", "id", id));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private ProductionBatchResponse toResponse(ProductionBatch b) {
        boolean planned = b.getStatus() == ProductionBatchStatus.PLANNED;
        List<ProductionBatchResponse.Component> components = new ArrayList<>();
        boolean allAvailable = true;
        for (ProductionBatchComponent c : b.getComponents()) {
            BigDecimal available = planned ? inventoryStockService.getStockLevel(c.getComponent().getId()).released() : null;
            BigDecimal shortBy = planned ? c.getRequiredQuantity().subtract(available).max(BigDecimal.ZERO) : null;
            if (planned && shortBy.signum() > 0) {
                allAvailable = false;
            }
            components.add(ProductionBatchResponse.Component.builder()
                    .lineNumber(c.getLineNumber())
                    .productId(c.getComponent().getId())
                    .productCode(c.getComponent().getCode())
                    .productName(c.getComponent().getName())
                    .unit(c.getComponent().getUnitOfMeasure())
                    .requiredQuantity(c.getRequiredQuantity())
                    .issuedQuantity(c.getIssuedQuantity())
                    .availableQuantity(available)
                    .shortQuantity(shortBy)
                    .build());
        }
        List<Long> lotIds = new ArrayList<>(b.getIssues().stream().map(ProductionLotIssue::getMaterialLotId).toList());
        if (b.getOutputLotId() != null) {
            lotIds.add(b.getOutputLotId());
        }
        Map<Long, MaterialLot> lots = lotIds.isEmpty() ? Map.of() : inventoryStockService.getLotsById(lotIds);
        BigDecimal materialSoFar = b.getMaterialCost() != null ? b.getMaterialCost()
                : b.getIssues().isEmpty() ? null : b.getIssues().stream().map(i -> i.getQuantity().multiply(i.getUnitCost()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, java.math.RoundingMode.HALF_UP);
        return ProductionBatchResponse.builder()
                .id(b.getId())
                .batchNumber(b.getBatchNumber())
                .productId(b.getProduct().getId())
                .productCode(b.getProduct().getCode())
                .productName(b.getProduct().getName())
                .unit(b.getProduct().getUnitOfMeasure())
                .status(b.getStatus())
                .plannedQuantity(b.getPlannedQuantity())
                .actualQuantity(b.getActualQuantity())
                .plannedDate(b.getPlannedDate())
                .sourceSalesOrderId(b.getSourceSalesOrderId())
                .startedAt(b.getStartedAt())
                .completedAt(b.getCompletedAt())
                .materialCost(materialSoFar)
                .conversionCost(b.getConversionCost())
                .unitCost(b.getUnitCost())
                .yieldPercent(b.getYieldPercent())
                .wasteQuantity(b.getWasteQuantity())
                .outputLotId(b.getOutputLotId())
                .outputLotNumber(b.getOutputLotId() != null && lots.containsKey(b.getOutputLotId())
                        ? lots.get(b.getOutputLotId()).getLotNumber() : null)
                .notes(b.getNotes())
                .cancellationReason(b.getCancellationReason())
                .materialsAvailable(planned ? allAvailable : null)
                .createdAt(b.getCreatedAt())
                .components(components)
                .issues(b.getIssues().stream().map(i -> {
                    MaterialLot lot = lots.get(i.getMaterialLotId());
                    return ProductionBatchResponse.Issue.builder()
                            .lotId(i.getMaterialLotId())
                            .lotNumber(lot != null ? lot.getLotNumber() : null)
                            .productCode(lot != null ? lot.getProduct().getCode() : null)
                            .quantity(i.getQuantity())
                            .unitCost(i.getUnitCost())
                            .build();
                }).toList())
                .build();
    }
}
