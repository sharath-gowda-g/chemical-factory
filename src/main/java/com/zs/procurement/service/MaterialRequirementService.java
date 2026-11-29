package com.zs.procurement.service;

import com.zs.sales.event.SalesOrderCancelledEvent;
import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.service.InventoryStockService;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.model.MaterialRequirement;
import com.zs.procurement.repository.MaterialRequirementRepository;
import com.zs.product.model.Product;
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Service class implementing Material Requirements Planning (MRP) calculations.
 */
@Service
@RequiredArgsConstructor
public class MaterialRequirementService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final MaterialRequirementRepository materialRequirementRepository;
    private static final int NOTES_MAX_LENGTH = 500;

    private final SalesOrderService salesOrderService;
    private final InventoryStockService inventoryStockService;

    /**
     * Calculates shortages for all line items in a Sales Order:
     * Shortage = max(0, Required Quantity - Current Available Stock).
     * Automatically updates or creates MaterialRequirement records in the database.
     *
     * @param salesOrderId The sales order database ID.
     * @return List of MaterialRequirementResponse representing each item's shortage status.
     * @throws ResourceNotFoundException If the sales order does not exist.
     */
    @Transactional
    public List<MaterialRequirementResponse> calculateAndGetRequirementsBySalesOrder(Long salesOrderId) {
        SalesOrder salesOrder = salesOrderService.getSalesOrderEntity(salesOrderId);

        if (salesOrder.getStatus() == SalesOrderStatus.DELIVERED
                || salesOrder.getStatus() == SalesOrderStatus.CANCELLED) {
            Optional<MaterialRequirement> existingReq = materialRequirementRepository
                    .findBySalesOrderIdAndProductId(salesOrderId, salesOrder.getProduct().getId());
            if (existingReq.isPresent()) {
                MaterialRequirement req = existingReq.get();
                req.setShortageQuantity(BigDecimal.ZERO);
                req.setStatus(RequirementStatus.STOCK_ALLOCATED);
                MaterialRequirement saved = materialRequirementRepository.save(req);
                return List.of(mapToResponse(saved));
            }
            return List.of();
        }

        List<MaterialRequirementResponse> responses = new ArrayList<>();
        Product product = salesOrder.getProduct();
        BigDecimal requiredQty = salesOrder.getOrderedQuantity();

        BigDecimal currentStock = inventoryStockService.getStockLevel(product.getId()).released();

        BigDecimal shortageQty = requiredQty.subtract(currentStock).max(BigDecimal.ZERO);

        RequirementStatus status = shortageQty.compareTo(BigDecimal.ZERO) > 0
                ? RequirementStatus.PURCHASE_REQUISITION_RAISED
                : RequirementStatus.STOCK_ALLOCATED;

        String reqNumber = String.format("MR-%s", salesOrder.getOrderNumber());

        Optional<MaterialRequirement> existingReq = materialRequirementRepository
                .findBySalesOrderIdAndProductId(salesOrderId, product.getId());

        MaterialRequirement req;
        if (existingReq.isPresent()) {
            req = existingReq.get();
            req.setRequiredQuantity(requiredQty);
            req.setCurrentStockQuantity(currentStock);
            req.setShortageQuantity(shortageQty);
            req.setStatus(status);
        } else {
            req = MaterialRequirement.builder()
                    .requirementNumber(reqNumber)
                    .product(product)
                    .salesOrder(salesOrder)
                    .requiredQuantity(requiredQty)
                    .currentStockQuantity(currentStock)
                    .shortageQuantity(shortageQty)
                    .unit(salesOrder.getUnit())
                    .requiredByDate(salesOrder.getExpectedDeliveryDate() != null
                            ? salesOrder.getExpectedDeliveryDate()
                            : LocalDate.now().plusDays(7))
                    .status(status)
                    .notes(String.format("Calculated for Sales Order %s (Ordered: %s %s, Shortage: %s %s)",
                            salesOrder.getOrderNumber(), requiredQty, salesOrder.getUnit(), shortageQty, salesOrder.getUnit()))
                    .build();
        }

        MaterialRequirement saved = materialRequirementRepository.save(req);
        responses.add(mapToResponse(saved));

        return responses;
    }

    /**
     * Lists all material requirements across the factory.
     *
     * @return List of all MaterialRequirementResponses.
     */
    @Transactional(readOnly = true)
    public List<MaterialRequirementResponse> getAllRequirements() {
        return materialRequirementRepository.findAll(OLDEST_FIRST).stream()
                .filter(r -> r.getSalesOrder() == null || r.getSalesOrder().getStatus() == SalesOrderStatus.CONFIRMED)
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Retrieves a single requirement by database ID.
     *
     * @param id Requirement database ID.
     * @return MaterialRequirementResponse.
     * @throws ResourceNotFoundException If requirement not found.
     */
    @Transactional(readOnly = true)
    public MaterialRequirementResponse getRequirementById(Long id) {
        MaterialRequirement req = materialRequirementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MaterialRequirement", "id", id));
        return mapToResponse(req);
    }

    /**
     * Records the automatic sourcing outcome on the order's material requirement (creating or
     * refreshing the requirement first), so staff can see later what was ordered and what is
     * still uncovered.
     *
     * @param salesOrderId the new sales order
     * @param outcome      human-readable sourcing summary
     */
    @Transactional
    public void recordSourcingOutcome(Long salesOrderId, String outcome) {
        calculateAndGetRequirementsBySalesOrder(salesOrderId);
        SalesOrder order = salesOrderService.getSalesOrderEntity(salesOrderId);
        materialRequirementRepository.findBySalesOrderIdAndProductId(salesOrderId, order.getProduct().getId())
                .ifPresent(req -> {
                    req.setNotes(outcome.length() > NOTES_MAX_LENGTH ? outcome.substring(0, NOTES_MAX_LENGTH - 1) + "…" : outcome);
                    materialRequirementRepository.save(req);
                });
    }

    /**
     * Releases the material requirements of a cancelled order: there is no longer any demand.
     * Purchase orders already placed are kept (they may be cancelled separately).
     */
    @EventListener
    @Transactional
    public void onSalesOrderCancelled(SalesOrderCancelledEvent event) {
        for (MaterialRequirement req : materialRequirementRepository.findBySalesOrderId(event.salesOrderId())) {
            req.setShortageQuantity(BigDecimal.ZERO);
            req.setStatus(RequirementStatus.STOCK_ALLOCATED);
            String note = "Order cancelled: " + event.reason();
            req.setNotes(note.length() > NOTES_MAX_LENGTH ? note.substring(0, NOTES_MAX_LENGTH - 1) + "…" : note);
            materialRequirementRepository.save(req);
        }
    }

    /**
     * Closes the material requirements of a delivered order: its demand has been fulfilled from stock.
     * Runs synchronously inside the dispatch transaction, so it commits or rolls back with it.
     *
     * @param event the delivered sales order
     */
    @EventListener
    @Transactional
    public void onSalesOrderDelivered(SalesOrderDeliveredEvent event) {
        for (MaterialRequirement req : materialRequirementRepository.findBySalesOrderId(event.salesOrderId())) {
            req.setShortageQuantity(BigDecimal.ZERO);
            req.setStatus(RequirementStatus.STOCK_ALLOCATED);
            materialRequirementRepository.save(req);
        }
    }

    /**
     * Maps MaterialRequirement entity to DTO.
     *
     * @param r The MaterialRequirement entity.
     * @return The response DTO.
     */
    private MaterialRequirementResponse mapToResponse(MaterialRequirement r) {
        return MaterialRequirementResponse.builder()
                .id(r.getId())
                .requirementNumber(r.getRequirementNumber())
                .salesOrderId(r.getSalesOrder() != null ? r.getSalesOrder().getId() : null)
                .salesOrderNumber(r.getSalesOrder() != null ? r.getSalesOrder().getOrderNumber() : null)
                .productCode(r.getProduct().getCode())
                .requiredQuantity(r.getRequiredQuantity())
                .currentStockQuantity(r.getCurrentStockQuantity())
                .shortageQuantity(r.getShortageQuantity())
                .unit(r.getUnit())
                .status(r.getStatus())
                .notes(r.getNotes())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
