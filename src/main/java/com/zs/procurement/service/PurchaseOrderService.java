package com.zs.procurement.service;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.model.PurchaseOrder;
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
     * @throws ResourceNotFoundException  If supplierId or productId is invalid.
     */
    @Transactional
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        String poNumber = (request.getPoNumber() != null && !request.getPoNumber().isBlank())
                ? request.getPoNumber().trim().toUpperCase()
                : "PO-" + System.currentTimeMillis();

        if (purchaseOrderRepository.existsByPoNumber(poNumber)) {
            throw new DuplicateResourceException("PurchaseOrder", "poNumber", poNumber);
        }

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", request.getSupplierId()));

        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", request.getProductId()));

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        LocalDate expectedDeliveryDate = request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7);

        BigDecimal totalAmount = request.getOrderedQuantity().multiply(request.getUnitPrice());

        PurchaseOrder purchaseOrder = PurchaseOrder.builder()
                .poNumber(poNumber)
                .supplier(supplier)
                .product(product)
                .orderedQuantity(request.getOrderedQuantity())
                .unit(request.getUnit() != null ? request.getUnit() : product.getUnitOfMeasure())
                .unitPrice(request.getUnitPrice())
                .totalAmount(totalAmount)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(PurchaseOrderStatus.APPROVED)
                .currency(request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "USD")
                .notes(request.getNotes())
                .build();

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
        return PurchaseOrderResponse.builder()
                .id(po.getId())
                .poNumber(po.getPoNumber())
                .supplierCode(po.getSupplier().getSupplierCode())
                .productCode(po.getProduct().getCode())
                .orderedQuantity(po.getOrderedQuantity())
                .unit(po.getUnit())
                .unitPrice(po.getUnitPrice())
                .totalAmount(po.getTotalAmount())
                .status(po.getStatus())
                .createdAt(po.getCreatedAt())
                .build();
    }
}
