package com.zs.inventory.service;

import com.zs.audit.Audited;
import com.zs.common.enums.LotStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.dto.ReceiveLotRequest;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.procurement.model.PurchaseOrder;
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

    /**
     * Receives shipment against a purchase order and creates an internal chemical lot in QUARANTINE.
     *
     * @param request The receive lot payload containing the purchaseOrderId.
     * @return Created MaterialLotResponse object.
     */
    @Transactional
    @Audited(action = "LOT_RECEIVED", entityType = "MaterialLot",
            details = "#result.lotNumber + ': ' + #result.quantity + ' ' + #result.unit + ' into quarantine'")
    public MaterialLotResponse receiveLot(ReceiveLotRequest request) {
        PurchaseOrder po = purchaseOrderService.getPurchaseOrderEntity(request.getPurchaseOrderId());

        String lotNumber = String.format("LOT-%s-%s",
                po.getProduct().getCode().replace(" ", "-"),
                po.getPoNumber().replace(" ", "-"));

        BigDecimal lotCost = po.getUnitPrice() != null ? po.getUnitPrice() : po.getProduct().getStandardCost();

        MaterialLot lot = MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(po.getProduct())
                .purchaseOrder(po)
                .quantity(po.getOrderedQuantity())
                .unitCost(lotCost)
                .unit(po.getUnit())
                .status(LotStatus.QUARANTINE)
                .location("Quarantine Warehouse Zone")
                .build();

        MaterialLot saved = materialLotRepository.save(lot);

        purchaseOrderService.markReceived(po);

        return mapLotToResponse(saved);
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

    /**
     * Maps MaterialLot entity to response DTO.
     */
    public MaterialLotResponse mapLotToResponse(MaterialLot lot) {
        BigDecimal unitCost = lot.getUnitCost();
        if (unitCost == null && lot.getPurchaseOrder() != null) {
            unitCost = lot.getPurchaseOrder().getUnitPrice();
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
                .build();
    }
}
