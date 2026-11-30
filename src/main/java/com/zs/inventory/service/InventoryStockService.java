package com.zs.inventory.service;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.enums.LotStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.audit.Audited;
import com.zs.common.security.CurrentUser;
import com.zs.inventory.dto.StockMovementResponse;
import com.zs.inventory.model.LotAllocationEntry;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.model.StockMovement;
import com.zs.inventory.repository.LotAllocationRepository;
import com.zs.inventory.repository.StockMovementRepository;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.inventory.repository.MaterialLotRepository.ProductStockRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Inventory module API for stock levels, FIFO lot access and lot state transitions.
 * <p>
 * This is the only way other modules read or change lots. It depends on nothing outside the
 * inventory module, so any module can use it without creating dependency cycles.
 */
@Service
@RequiredArgsConstructor
public class InventoryStockService {


    private static final Set<LotStatus> STOCK_STATUSES = EnumSet.of(LotStatus.RELEASED, LotStatus.QUARANTINE);

    private final MaterialLotRepository materialLotRepository;
    private final LotAllocationRepository lotAllocationRepository;
    private final StockMovementRepository stockMovementRepository;
    private final Clock clock;

    /** Today in the factory's time zone (from the injected clock, so it can be fixed in tests). */
    LocalDate today() {
        return LocalDate.now(clock);
    }

    // ------------------------------------------------------------------ stock levels

    @Transactional(readOnly = true)
    public StockLevel getStockLevel(Long productId) {
        return toStockLevels(materialLotRepository.sumQuantityByStatusForProduct(productId, STOCK_STATUSES, today()))
                .getOrDefault(productId, StockLevel.EMPTY);
    }

    /** Stock levels for every product that has stock; products without lots are absent (use {@link StockLevel#EMPTY}). */
    @Transactional(readOnly = true)
    public Map<Long, StockLevel> getStockLevelsForAllProducts() {
        return toStockLevels(materialLotRepository.sumQuantityByProductAndStatus(STOCK_STATUSES, today()));
    }

    private static Map<Long, StockLevel> toStockLevels(List<ProductStockRow> rows) {
        Map<Long, BigDecimal[]> totals = new HashMap<>();
        for (ProductStockRow row : rows) {
            BigDecimal[] t = totals.computeIfAbsent(row.getProductId(), id -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            int idx = row.getStatus() == LotStatus.RELEASED ? 0 : 1;
            t[idx] = t[idx].add(row.getQuantity());
        }
        Map<Long, StockLevel> result = new HashMap<>();
        totals.forEach((id, t) -> result.put(id, new StockLevel(t[0], t[1])));
        return result;
    }

    // ------------------------------------------------------------------ FIFO lot snapshots (read-only)

    @Transactional(readOnly = true)
    public FifoLots getFifoLots(Long productId) {
        return new FifoLots(
                materialLotRepository.findFifo(productId, LotStatus.RELEASED, today()),
                materialLotRepository.findFifo(productId, LotStatus.QUARANTINE, today()));
    }

    /** FIFO snapshots for several products in one query. Products without lots map to {@link FifoLots#EMPTY}. */
    @Transactional(readOnly = true)
    public Map<Long, FifoLots> getFifoLots(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<MaterialLot>> released = new HashMap<>();
        Map<Long, List<MaterialLot>> quarantine = new HashMap<>();
        for (MaterialLot lot : materialLotRepository.findFifoByProductsAndStatuses(productIds, STOCK_STATUSES, today())) {
            Map<Long, List<MaterialLot>> target = lot.getStatus() == LotStatus.RELEASED ? released : quarantine;
            target.computeIfAbsent(lot.getProduct().getId(), id -> new ArrayList<>()).add(lot);
        }
        Map<Long, FifoLots> result = new HashMap<>();
        for (Long id : productIds) {
            result.put(id, new FifoLots(released.getOrDefault(id, List.of()), quarantine.getOrDefault(id, List.of())));
        }
        return result;
    }

    /** All lots (any status) of the given products, grouped by product id, oldest first. */
    @Transactional(readOnly = true)
    public Map<Long, List<MaterialLot>> getAllLotsByProduct(Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return materialLotRepository.findAllByProducts(productIds).stream()
                .collect(Collectors.groupingBy(l -> l.getProduct().getId()));
    }

    // ------------------------------------------------------------------ dispatch

    /**
     * Locks the product's released lots (oldest first) for the rest of the current transaction.
     * Must be called inside a read-write transaction.
     */
    @Transactional
    public List<MaterialLot> lockReleasedLotsFifo(Long productId) {
        return materialLotRepository.findFifoForUpdate(productId, LotStatus.RELEASED, today());
    }

    /**
     * Consumes {@code quantity} from the given lots in order, for one sales order line. Fully used lots
     * become CONSUMED and are tagged with the consumer reference; a partially used lot keeps its status
     * with reduced quantity. Every take is recorded as a {@link LotAllocationEntry} (exact cost trace)
     * and a CONSUMED {@link StockMovement}. The caller must have verified that the lots hold enough stock.
     *
     * @param salesOrderLineId  the order line being fulfilled
     * @param consumerReference human-readable reference (the order number)
     */
    @Transactional
    public List<LotAllocation> consumeFifo(List<MaterialLot> lots, BigDecimal quantity, Long salesOrderLineId,
                                           String consumerReference) {
        List<LotAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (MaterialLot lot : lots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal taken = lot.consume(remaining, consumerReference);
            remaining = remaining.subtract(taken);
            allocations.add(new LotAllocation(lot, taken));
            materialLotRepository.save(lot);

            lotAllocationRepository.save(LotAllocationEntry.builder()
                    .materialLot(lot)
                    .salesOrderLineId(salesOrderLineId)
                    .quantity(taken)
                    .unitCost(lot.resolveRawMaterialUnitCost(lot.getProduct().fallbackRawMaterialCost()))
                    .allocatedAt(LocalDateTime.now())
                    .build());
            recordMovement(lot, StockMovement.Type.CONSUMED, taken.negate(), "SALES_ORDER_LINE", salesOrderLineId,
                    "Dispatched for " + consumerReference);
        }
        return allocations;
    }

    // ------------------------------------------------------------------ production

    /**
     * Issues raw material to a production batch: takes {@code quantity} from the product's released,
     * unexpired lots (earliest expiry first), locking them, and records CONSUMED movements against
     * the batch.
     *
     * @return the lots taken from, with quantities (for cost and traceability)
     * @throws BusinessRuleViolationException if released stock is short
     */
    @Transactional
    public List<LotAllocation> issueToProduction(Long productId, BigDecimal quantity, Long batchId, String batchNumber) {
        List<MaterialLot> lots = lockReleasedLotsFifo(productId);
        BigDecimal available = lots.stream().map(MaterialLot::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (available.compareTo(quantity) < 0) {
            String code = lots.isEmpty() ? String.valueOf(productId) : lots.get(0).getProduct().getCode();
            throw new BusinessRuleViolationException(String.format("Not enough released %s for %s: need %s, have %s.",
                    code, batchNumber, quantity.stripTrailingZeros().toPlainString(), available.stripTrailingZeros().toPlainString()));
        }
        List<LotAllocation> taken = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (MaterialLot lot : lots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal qty = lot.consume(remaining, batchNumber);
            remaining = remaining.subtract(qty);
            taken.add(new LotAllocation(lot, qty));
            materialLotRepository.save(lot);
            recordMovement(lot, StockMovement.Type.CONSUMED, qty.negate(), "PRODUCTION_BATCH", batchId,
                    "Issued to production batch " + batchNumber);
        }
        return taken;
    }

    /** Books a production batch's output as a new QUARANTINE lot, recorded as PRODUCED in the ledger. */
    @Transactional
    public MaterialLot receiveProducedLot(MaterialLot lot, String batchNumber) {
        MaterialLot saved = materialLotRepository.save(lot);
        recordMovement(saved, StockMovement.Type.PRODUCED, saved.getQuantity(), "PRODUCTION_BATCH", saved.getProductionBatchId(),
                "Made by production batch " + batchNumber + "; awaiting QC");
        return saved;
    }

    /** Lots by id (e.g. to show which lots went into a production batch). */
    @Transactional(readOnly = true)
    public Map<Long, MaterialLot> getLotsById(Collection<Long> lotIds) {
        return materialLotRepository.findAllById(lotIds).stream().collect(java.util.stream.Collectors.toMap(MaterialLot::getId, l -> l));
    }

    // ------------------------------------------------------------------ quality control

    /** Loads a lot and row-locks it so two inspections of the same lot cannot interleave. */
    @Transactional
    public MaterialLot getLotForUpdate(Long lotId) {
        return materialLotRepository.findByIdForUpdate(lotId)
                .orElseThrow(() -> new ResourceNotFoundException("MaterialLot", "id", lotId));
    }

    @Transactional
    public void releaseAfterQc(MaterialLot lot, String inspectionNumber) {
        lot.release(today());
        materialLotRepository.save(lot);
        recordMovement(lot, StockMovement.Type.RELEASED, BigDecimal.ZERO, "QUALITY_INSPECTION", null,
                "QC passed (" + inspectionNumber + "): available for dispatch");
    }

    @Transactional
    public void rejectAfterQc(MaterialLot lot, String inspectionNumber) {
        lot.reject();
        materialLotRepository.save(lot);
        recordMovement(lot, StockMovement.Type.REJECTED, BigDecimal.ZERO, "QUALITY_INSPECTION", null,
                "QC failed (" + inspectionNumber + "): isolated");
    }

    // ------------------------------------------------------------------ shelf life

    private static final Set<LotStatus> EXPIRABLE = EnumSet.of(LotStatus.QUARANTINE, LotStatus.RELEASED);

    /**
     * Marks every quarantined or released lot whose expiry date has passed as EXPIRED and records the
     * change in the stock ledger. Safe to run repeatedly and on several instances at once: each lot is
     * row-locked and re-checked before it is changed.
     */
    @Transactional
    @Audited(action = "LOTS_EXPIRED", entityType = "MaterialLot", entityId = "'batch'",
            details = "#result.expiredCount() + ' lot(s) expired: ' + #result.lotNumbers()")
    public ExpiryRunResult expireLots() {
        LocalDate today = today();
        List<String> expired = new ArrayList<>();
        for (Long lotId : materialLotRepository.findExpiredLotIds(EXPIRABLE, today)) {
            MaterialLot lot = materialLotRepository.findByIdForUpdate(lotId).orElse(null);
            if (lot == null || !EXPIRABLE.contains(lot.getStatus()) || !lot.isExpiredOn(today)) {
                continue; // already handled by a concurrent run
            }
            lot.expire(today);
            materialLotRepository.save(lot);
            recordMovement(lot, StockMovement.Type.EXPIRED, BigDecimal.ZERO, null, null,
                    "Expired on " + lot.getExpiryDate() + ": blocked from dispatch");
            expired.add(lot.getLotNumber());
        }
        return new ExpiryRunResult(expired.size(), expired);
    }

    /** Result of an expiry run. */
    public record ExpiryRunResult(int expiredCount, List<String> lotNumbers) {
    }

    /** Quarantined or released lots expiring within {@code days} days (including today), soonest first. */
    @Transactional(readOnly = true)
    public List<MaterialLot> getLotsExpiringWithin(int days) {
        LocalDate today = today();
        return materialLotRepository.findExpiringBetween(EXPIRABLE, today, today.plusDays(Math.max(days, 0)));
    }

    // ------------------------------------------------------------------ stock ledger and traceability

    /** Appends a stock ledger entry for a lot (quantity is the signed change; 0 for status-only changes). */
    @Transactional
    public void recordMovement(MaterialLot lot, StockMovement.Type type, BigDecimal quantity,
                               String referenceType, Long referenceId, String note) {
        stockMovementRepository.save(StockMovement.builder()
                .occurredAt(LocalDateTime.now())
                .materialLot(lot)
                .productId(lot.getProduct().getId())
                .movementType(type)
                .quantity(quantity)
                .balanceAfter(lot.getQuantity())
                .referenceType(referenceType)
                .referenceId(referenceId)
                .actorEmail(CurrentUser.emailOrNull())
                .note(note)
                .build());
    }

    /** A lot's ledger, oldest first. */
    @Transactional(readOnly = true)
    public List<StockMovementResponse> getMovements(Long lotId) {
        requireLot(lotId);
        return stockMovementRepository.findByMaterialLotIdOrderByOccurredAtAscIdAsc(lotId).stream()
                .map(StockMovementResponse::from)
                .toList();
    }

    /** Allocations that consumed a lot, oldest first. */
    @Transactional(readOnly = true)
    public List<LotAllocationEntry> getAllocationsForLot(Long lotId) {
        requireLot(lotId);
        return lotAllocationRepository.findByMaterialLotIdOrderByIdAsc(lotId);
    }

    /** Exact lot allocations of the given sales order lines, grouped by line id. */
    @Transactional(readOnly = true)
    public Map<Long, List<LotAllocationEntry>> getAllocationsForOrderLines(Collection<Long> salesOrderLineIds) {
        if (salesOrderLineIds.isEmpty()) {
            return Map.of();
        }
        return lotAllocationRepository.findBySalesOrderLineIdInOrderByIdAsc(salesOrderLineIds).stream()
                .collect(Collectors.groupingBy(LotAllocationEntry::getSalesOrderLineId));
    }

    private MaterialLot requireLot(Long lotId) {
        return materialLotRepository.findById(lotId)
                .orElseThrow(() -> new ResourceNotFoundException("MaterialLot", "id", lotId));
    }
}
