package com.zs.procurement.service;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.audit.Audited;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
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

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierService supplierService;
    private final ProductService productService;

    /**
     * Creates and saves a new Purchase Order with calculated totals and APPROVED status.
     *
     * @param request Purchase order payload.
     * @return Created PurchaseOrderResponse.
     * @throws DuplicateResourceException If poNumber already exists.
     * @throws ResourceNotFoundException  If supplierId or productId is invalid.
     * @throws InvalidRequestException    If the supplier does not supply the chemical, or the quantity
     *                                    exceeds the supplier's maximum supply quantity.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_CREATED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ': ' + #result.orderedQuantity + ' ' + #result.unit + ' ' + #result.productCode"
                    + " + ' from ' + #result.supplierCode + ' @ ' + #result.unitPrice")
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        String poNumber = (request.getPoNumber() != null && !request.getPoNumber().isBlank())
                ? request.getPoNumber().trim().toUpperCase()
                : "PO-" + System.currentTimeMillis();

        if (purchaseOrderRepository.existsByPoNumber(poNumber)) {
            throw new DuplicateResourceException("PurchaseOrder", "poNumber", poNumber);
        }

        SupplierProduct offer = supplierService.requireOffer(
                request.getSupplierId(), request.getProductId(), request.getOrderedQuantity());
        Supplier supplier = offer.getSupplier();
        Product product = offer.getProduct();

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
                .currency("INR")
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
        return purchaseOrderRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Purchase orders placed with one supplier, newest first (supplier portal).
     *
     * @param supplierId the supplier whose orders to return
     */
    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> getPurchaseOrdersForSupplier(Long supplierId) {
        return purchaseOrderRepository.findBySupplierId(supplierId, NEWEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * One purchase order, only if it was placed with the given supplier. Orders of other suppliers
     * are reported as not found, so their existence is not revealed.
     *
     * @throws ResourceNotFoundException If no such order exists for this supplier.
     */
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderForSupplier(Long id, Long supplierId) {
        PurchaseOrder po = purchaseOrderRepository.findByIdAndSupplierId(id, supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
        return mapToResponse(po);
    }

    /**
     * Cancels a purchase order that has not been received yet.
     *
     * @throws BusinessRuleViolationException If the order is not APPROVED (e.g. already received).
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_CANCELLED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ': ' + #reason")
    public PurchaseOrderResponse cancelPurchaseOrder(Long id, String reason) {
        PurchaseOrder po = getPurchaseOrderEntity(id);
        if (po.getStatus() != PurchaseOrderStatus.APPROVED) {
            throw new BusinessRuleViolationException("Only purchase orders not yet received can be cancelled; "
                    + po.getPoNumber() + " is " + po.getStatus() + ".");
        }
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setCancellationReason(reason.trim());
        return mapToResponse(purchaseOrderRepository.save(po));
    }

    // ------------------------------------------------------------------ module API for other modules

    /**
     * Places a purchase order automatically from a supplier's catalog offer, at the offer's price.
     * Used by procurement planning when a customer order creates a shortage.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_AUTO_PLACED", entityType = "PurchaseOrder",
            details = "#poNumber + ': ' + #quantity + ' ' + #offer.product.code + ' from ' + #offer.supplier.supplierCode"
                    + " + ' @ ' + #offer.unitPrice")
    public PurchaseOrder createFromOffer(SupplierProduct offer, BigDecimal quantity, String poNumber, String notes) {
        LocalDate orderDate = LocalDate.now();
        PurchaseOrder po = PurchaseOrder.builder()
                .poNumber(poNumber)
                .supplier(offer.getSupplier())
                .product(offer.getProduct())
                .orderedQuantity(quantity)
                .unit(offer.getProduct().getUnitOfMeasure())
                .unitPrice(offer.getUnitPrice())
                .totalAmount(quantity.multiply(offer.getUnitPrice()))
                .orderDate(orderDate)
                .expectedDeliveryDate(orderDate.plusDays(7))
                .status(PurchaseOrderStatus.APPROVED)
                .currency("INR")
                .notes(notes)
                .build();
        return purchaseOrderRepository.save(po);
    }

    /** Quantity of a chemical on purchase orders placed but not yet received. */
    @Transactional(readOnly = true)
    public BigDecimal getOpenOrderedQuantity(Long productId) {
        return purchaseOrderRepository.sumOrderedQuantity(productId, PurchaseOrderStatus.APPROVED);
    }

    /**
     * Loads a purchase order entity for use by other modules (e.g. inventory receiving).
     *
     * @throws ResourceNotFoundException If purchase order not found.
     */
    @Transactional(readOnly = true)
    public PurchaseOrder getPurchaseOrderEntity(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
    }

    /** Marks a purchase order as received once its shipment has been booked into inventory. */
    @Transactional
    public void markReceived(PurchaseOrder po) {
        po.setStatus(PurchaseOrderStatus.RECEIVED);
        purchaseOrderRepository.save(po);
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
                .productName(po.getProduct().getName())
                .orderedQuantity(po.getOrderedQuantity())
                .unit(po.getUnit())
                .unitPrice(po.getUnitPrice())
                .totalAmount(po.getTotalAmount())
                .status(po.getStatus())
                .orderDate(po.getOrderDate())
                .expectedDeliveryDate(po.getExpectedDeliveryDate())
                .currency(po.getCurrency())
                .notes(po.getNotes())
                .cancellationReason(po.getCancellationReason())
                .createdAt(po.getCreatedAt())
                .build();
    }
}
