package com.zs.procurement.service;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.RequirementStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.model.MaterialRequirement;
import com.zs.procurement.repository.MaterialRequirementRepository;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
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

    private final MaterialRequirementRepository materialRequirementRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final MaterialLotRepository materialLotRepository;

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
        SalesOrder salesOrder = salesOrderRepository.findById(salesOrderId)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", salesOrderId));

        if (salesOrder.getStatus() == com.zs.common.enums.SalesOrderStatus.DELIVERED
                || salesOrder.getStatus() == com.zs.common.enums.SalesOrderStatus.CANCELLED) {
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

        List<MaterialLot> releasedLots = materialLotRepository.findByProductIdAndStatus(product.getId(), LotStatus.RELEASED);
        BigDecimal currentStock = releasedLots.stream()
                .map(MaterialLot::getQuantity)
                .filter(q -> q != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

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
        return materialRequirementRepository.findAll().stream()
                .filter(r -> r.getSalesOrder() == null || r.getSalesOrder().getStatus() == com.zs.common.enums.SalesOrderStatus.CONFIRMED)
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
                .createdAt(r.getCreatedAt())
                .build();
    }
}
