package com.zs.procurement.service;

import com.zs.common.enums.OrderItemStatus;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderItemRequest;
import com.zs.procurement.dto.PurchaseOrderItemResponse;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderItem;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.repository.SupplierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic and order generation for purchase orders.
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;

    /**
     * Creates and saves a new Purchase Order with calculated totals and APPROVED status.
     *
     * @param request Purchase order payload.
     * @return Created PurchaseOrderResponse.
     * @throws DuplicateResourceException If poNumber already exists.
     * @throws ResourceNotFoundException  If supplierId or any productId is invalid.
     */
    @Transactional
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        if (purchaseOrderRepository.existsByPoNumber(request.getPoNumber())) {
            throw new DuplicateResourceException("PurchaseOrder", "poNumber", request.getPoNumber());
        }

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", request.getSupplierId()));

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        LocalDate expectedDeliveryDate = request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7);

        PurchaseOrder purchaseOrder = PurchaseOrder.builder()
                .poNumber(request.getPoNumber().trim().toUpperCase())
                .supplier(supplier)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(PurchaseOrderStatus.APPROVED)
                .currency(request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "USD")
                .approvedBy(request.getApprovedBy() != null ? request.getApprovedBy() : "PROCUREMENT_MANAGER")
                .approvedAt(LocalDateTime.now())
                .notes(request.getNotes())
                .items(new ArrayList<>())
                .build();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (PurchaseOrderItemRequest itemReq : request.getItems()) {
            Product product = productRepository.findById(itemReq.getProductId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product", "id", itemReq.getProductId()));

            BigDecimal itemTotal = itemReq.getOrderedQuantity().multiply(itemReq.getUnitPrice());
            totalAmount = totalAmount.add(itemTotal);

            PurchaseOrderItem item = PurchaseOrderItem.builder()
                    .purchaseOrder(purchaseOrder)
                    .product(product)
                    .orderedQuantity(itemReq.getOrderedQuantity())
                    .receivedQuantity(BigDecimal.ZERO)
                    .unit(itemReq.getUnit() != null ? itemReq.getUnit() : product.getUnitOfMeasure())
                    .unitPrice(itemReq.getUnitPrice())
                    .totalPrice(itemTotal)
                    .expectedDeliveryDate(itemReq.getExpectedDeliveryDate() != null ? itemReq.getExpectedDeliveryDate() : expectedDeliveryDate)
                    .status(OrderItemStatus.ORDERED)
                    .notes(itemReq.getNotes())
                    .build();

            purchaseOrder.getItems().add(item);
        }

        purchaseOrder.setTotalAmount(totalAmount);
        PurchaseOrder saved = purchaseOrderRepository.save(purchaseOrder);
        return mapToResponse(saved);
    }

    /**
     * Looks up a purchase order by database ID.
     *
     * @param id The purchase order ID.
     * @return PurchaseOrderResponse.
     * @throws ResourceNotFoundException If purchase order not found.
     */
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderById(Long id) {
        PurchaseOrder po = purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
        return mapToResponse(po);
    }

    /**
     * Looks up a purchase order by PO number.
     *
     * @param poNumber Unique PO number.
     * @return PurchaseOrderResponse.
     * @throws ResourceNotFoundException If purchase order not found.
     */
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderByPoNumber(String poNumber) {
        PurchaseOrder po = purchaseOrderRepository.findByPoNumber(poNumber)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "poNumber", poNumber));
        return mapToResponse(po);
    }

    /**
     * Lists all purchase orders.
     *
     * @return List of all PurchaseOrderResponses.
     */
    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> getAllPurchaseOrders() {
        return purchaseOrderRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Maps PurchaseOrder entity to response DTO.
     *
     * @param po PurchaseOrder entity.
     * @return The response DTO.
     */
    private PurchaseOrderResponse mapToResponse(PurchaseOrder po) {
        List<PurchaseOrderItemResponse> itemResponses = po.getItems().stream()
                .map(item -> PurchaseOrderItemResponse.builder()
                        .id(item.getId())
                        .productId(item.getProduct().getId())
                        .productCode(item.getProduct().getCode())
                        .productName(item.getProduct().getName())
                        .orderedQuantity(item.getOrderedQuantity())
                        .receivedQuantity(item.getReceivedQuantity())
                        .unit(item.getUnit())
                        .unitPrice(item.getUnitPrice())
                        .totalPrice(item.getTotalPrice())
                        .expectedDeliveryDate(item.getExpectedDeliveryDate())
                        .status(item.getStatus())
                        .notes(item.getNotes())
                        .build())
                .collect(Collectors.toList());

        return PurchaseOrderResponse.builder()
                .id(po.getId())
                .poNumber(po.getPoNumber())
                .supplierId(po.getSupplier().getId())
                .supplierCode(po.getSupplier().getSupplierCode())
                .supplierName(po.getSupplier().getName())
                .orderDate(po.getOrderDate())
                .expectedDeliveryDate(po.getExpectedDeliveryDate())
                .status(po.getStatus())
                .totalAmount(po.getTotalAmount())
                .currency(po.getCurrency())
                .approvedBy(po.getApprovedBy())
                .approvedAt(po.getApprovedAt())
                .notes(po.getNotes())
                .items(itemResponses)
                .createdAt(po.getCreatedAt())
                .updatedAt(po.getUpdatedAt())
                .build();
    }
}
