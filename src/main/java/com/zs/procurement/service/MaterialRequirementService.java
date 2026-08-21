package com.zs.procurement.service;

import com.zs.common.enums.RequirementStatus;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.model.MaterialRequirement;
import com.zs.procurement.repository.MaterialRequirementRepository;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderItem;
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

        List<MaterialRequirementResponse> responses = new ArrayList<>();

        for (SalesOrderItem item : salesOrder.getItems()) {
            Product product = item.getProduct();
            BigDecimal requiredQty = item.getOrderedQuantity();

            BigDecimal currentStock = product.getSafetyStockQuantity() != null ? product.getSafetyStockQuantity() : BigDecimal.ZERO;
            BigDecimal reservedQty = BigDecimal.ZERO;

            BigDecimal availableQty = currentStock.subtract(reservedQty);
            BigDecimal shortageQty = requiredQty.subtract(availableQty);
            if (shortageQty.compareTo(BigDecimal.ZERO) < 0) {
                shortageQty = BigDecimal.ZERO;
            }

            RequirementStatus status = shortageQty.compareTo(BigDecimal.ZERO) > 0
                    ? RequirementStatus.PURCHASE_REQUISITION_RAISED
                    : RequirementStatus.STOCK_ALLOCATED;

            String reqNumber = String.format("MR-%s-ITEM-%d", salesOrder.getOrderNumber(), item.getId());

            Optional<MaterialRequirement> existingReq = materialRequirementRepository
                    .findBySalesOrderIdAndProductId(salesOrderId, product.getId());

            MaterialRequirement req;
            if (existingReq.isPresent()) {
                req = existingReq.get();
                req.setRequiredQuantity(requiredQty);
                req.setCurrentStockQuantity(currentStock);
                req.setReservedQuantity(reservedQty);
                req.setShortageQuantity(shortageQty);
                req.setStatus(status);
            } else {
                req = MaterialRequirement.builder()
                        .requirementNumber(reqNumber)
                        .product(product)
                        .salesOrder(salesOrder)
                        .requiredQuantity(requiredQty)
                        .currentStockQuantity(currentStock)
                        .reservedQuantity(reservedQty)
                        .shortageQuantity(shortageQty)
                        .unit(item.getUnit())
                        .requiredByDate(salesOrder.getExpectedDeliveryDate() != null
                                ? salesOrder.getExpectedDeliveryDate()
                                : LocalDate.now().plusDays(7))
                        .status(status)
                        .notes(String.format("Calculated for Sales Order %s (Ordered: %s %s, Shortage: %s %s)",
                                salesOrder.getOrderNumber(), requiredQty, item.getUnit(), shortageQty, item.getUnit()))
                        .build();
            }

            MaterialRequirement saved = materialRequirementRepository.save(req);
            responses.add(mapToResponse(saved));
        }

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
                .productId(r.getProduct().getId())
                .productCode(r.getProduct().getCode())
                .productName(r.getProduct().getName())
                .requiredQuantity(r.getRequiredQuantity())
                .currentStockQuantity(r.getCurrentStockQuantity())
                .reservedQuantity(r.getReservedQuantity())
                .shortageQuantity(r.getShortageQuantity())
                .unit(r.getUnit())
                .requiredByDate(r.getRequiredByDate())
                .status(r.getStatus())
                .notes(r.getNotes())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }
}
