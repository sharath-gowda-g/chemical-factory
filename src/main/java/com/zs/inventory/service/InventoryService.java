package com.zs.inventory.service;

import com.zs.audit.Audited;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.model.StockMovement;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.procurement.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class for inventory receiving and chemical lot management.
 */
@Service
@RequiredArgsConstructor
public class InventoryService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final MaterialLotRepository materialLotRepository;
    private final PurchaseOrderService purchaseOrderService;
    private final InventoryStockService inventoryStockService;

    /**
     * Receives a delivery against one purchase order line into a new QUARANTINE lot. The line may be
     * omitted for a single-line purchase order; the quantity may be omitted to receive everything
     * still outstanding. A smaller quantity is a partial delivery: the rest stays on order and each
     * later delivery becomes its own lot ({@code LOT-…-2}, {@code -3}, …).
     *
     * @throws InvalidRequestException        If the PO has several lines and none was named, or the line is not on the PO.
     * @throws BusinessRuleViolationException If the PO cannot be received yet (or any more), or the quantity exceeds what is outstanding.
     */
    @Transactional
    @Audited(action = "LOT_RECEIVED", entityType = "MaterialLot",
            details = "#result.lotNumber + ': ' + #result.quantity + ' ' + #result.unit + ' into quarantine'")
    public MaterialLotResponse receiveLot(ReceiveLotRequest request) {
        PurchaseOrder po = purchaseOrderService.getPurchaseOrderEntity(request.getPurchaseOrderId());
        PurchaseOrderLine line = selectLine(po, request.getPurchaseOrderLineId());
        if (line.isFullyReceived()) {
            throw new BusinessRuleViolationException("Line " + line.getLineNumber() + " (" + line.getProduct().getCode()
                    + ") of " + po.getPoNumber() + " has already been received.");
        }
        BigDecimal quantity = request.getQuantity() != null ? request.getQuantity() : line.outstandingQuantity();

        // Validates status and quantity (never more than outstanding) before anything is stored.
        purchaseOrderService.recordLineReceived(po, line, quantity);

        String baseLotNumber = String.format("LOT-%s-%s",
                line.getProduct().getCode().replace(" ", "-"),
                po.getPoNumber().replace(" ", "-"));
        long earlierDeliveries = line.getId() != null ? materialLotRepository.countByPurchaseOrderLineId(line.getId()) : 0;
        String lotNumber = earlierDeliveries == 0 ? baseLotNumber : baseLotNumber + "-" + (earlierDeliveries + 1);

        MaterialLot lot = materialLotRepository.save(MaterialLot.receive(lotNumber, line.getProduct(), line,
                quantity, line.getUnitPrice(), line.getUnit(),
                request.getManufacturingDate(), request.getExpiryDate()));

        String delivery = line.isFullyReceived() ? "" : String.format(" (partial: %s of %s %s)",
                plain(line.getReceivedQuantity()), plain(line.getOrderedQuantity()), line.getUnit());
        inventoryStockService.recordMovement(lot, StockMovement.Type.RECEIVED, lot.getQuantity(),
                "PURCHASE_ORDER_LINE", line.getId(), "Received from " + po.getPoNumber() + " into quarantine" + delivery);

        return mapLotToResponse(lot);
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static PurchaseOrderLine selectLine(PurchaseOrder po, Long lineId) {
        if (lineId == null) {
            if (po.getLines().size() != 1) {
                throw new InvalidRequestException("Purchase order " + po.getPoNumber() + " has " + po.getLines().size()
                        + " lines; specify purchaseOrderLineId.");
            }
            return po.getLines().get(0);
        }
        return po.getLines().stream()
                .filter(l -> lineId.equals(l.getId()))
                .findFirst()
                .orElseThrow(() -> new InvalidRequestException("Line " + lineId + " is not on purchase order " + po.getPoNumber() + "."));
    }

    /**
     * Retrieves a chemical lot by its database ID.
     *
     * @param id The MaterialLot ID.
     * @return MaterialLotResponse.
     */
    @Transactional(readOnly = true)
    public MaterialLotResponse getLotById(Long id) {
        MaterialLot lot = materialLotRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MaterialLot", "id", id));
        return mapLotToResponse(lot);
    }

    /**
     * Lists all chemical lots across the factory.
     *
     * @return List of MaterialLotResponses.
     */
    @Transactional(readOnly = true)
    public List<MaterialLotResponse> getAllLots() {
        return materialLotRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapLotToResponse)
                .collect(Collectors.toList());
    }

    /** Quarantined or released lots expiring within the given number of days, soonest first. */
    @Transactional(readOnly = true)
    public List<MaterialLotResponse> getLotsExpiringWithin(int days) {
        return inventoryStockService.getLotsExpiringWithin(days).stream().map(this::mapLotToResponse).toList();
    }

    /**
     * Maps MaterialLot entity to response DTO.
     */
    public MaterialLotResponse mapLotToResponse(MaterialLot lot) {
        BigDecimal unitCost = lot.getUnitCost();
        if (unitCost == null && lot.getPurchaseOrderLine() != null) {
            unitCost = lot.getPurchaseOrderLine().getUnitPrice();
        }
        if (unitCost == null && lot.getProduct() != null) {
            unitCost = lot.getProduct().getStandardCost();
        }

        return MaterialLotResponse.builder()
                .id(lot.getId())
                .lotNumber(lot.getLotNumber())
                .productCode(lot.getProduct().getCode())
                .quantity(lot.getQuantity())
                .unitCost(unitCost)
                .unit(lot.getUnit())
                .status(lot.getStatus())
                .location(lot.getLocation())
                .createdAt(lot.getCreatedAt())
                .purchaseOrderLineId(lot.getPurchaseOrderLine() != null ? lot.getPurchaseOrderLine().getId() : null)
                .poNumber(lot.getPurchaseOrderLine() != null ? lot.getPurchaseOrderLine().getPurchaseOrder().getPoNumber() : null)
                .productionBatchId(lot.getProductionBatchId())
                .manufacturingDate(lot.getManufacturingDate())
                .expiryDate(lot.getExpiryDate())
                .build();
    }
}
