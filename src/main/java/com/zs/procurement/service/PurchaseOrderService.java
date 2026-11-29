package com.zs.procurement.service;

import com.zs.audit.Audited;
import com.zs.common.dto.OrderLineRequest;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.procurement.dto.PurchaseOrderRequest;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.procurement.service.SourcingPlanner.Allocation;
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
 * Purchase orders: a header (supplier, dates, status) with one line per chemical. Every line must be
 * in the supplier's catalog and within its maximum supply. Lines are received individually; the
 * order becomes RECEIVED once every line has been received.
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierService supplierService;

    /**
     * Creates an APPROVED purchase order with one or more lines.
     *
     * @throws DuplicateResourceException If poNumber already exists.
     * @throws ResourceNotFoundException  If the supplier or a product does not exist.
     * @throws InvalidRequestException    If the supplier does not supply a chemical, or a quantity
     *                                    exceeds the supplier's maximum supply.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_CREATED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ' to ' + #result.supplierCode + ': ' + #result.lineCount + ' line(s), total ' + #result.totalAmount")
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        String poNumber = (request.getPoNumber() != null && !request.getPoNumber().isBlank())
                ? request.getPoNumber().trim().toUpperCase()
                : nextPoNumber();
        if (purchaseOrderRepository.existsByPoNumber(poNumber)) {
            throw new DuplicateResourceException("PurchaseOrder", "poNumber", poNumber);
        }

        Supplier supplier = supplierService.getSupplierEntity(request.getSupplierId());
        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        PurchaseOrder po = newHeader(poNumber, supplier, orderDate,
                request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7),
                request.getNotes());

        for (OrderLineRequest line : request.normalizedLines()) {
            SupplierProduct offer = supplierService.requireOffer(supplier.getId(), line.getProductId(), line.getOrderedQuantity());
            addLine(po, offer, line.getOrderedQuantity(), line.getUnitPrice());
        }
        return mapToResponse(saveWithTotal(po));
    }

    /**
     * Places one automatic purchase order with a supplier, one line per chemical, at the supplier's
     * catalog prices. Used by procurement planning when a sales order creates shortages.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_AUTO_PLACED", entityType = "PurchaseOrder",
            details = "#poNumber + ' to ' + #supplier.supplierCode + ': ' + #allocations.size() + ' line(s), total ' + #result.totalAmount")
    public PurchaseOrder createFromOffers(Supplier supplier, List<Allocation> allocations, String poNumber, String notes) {
        LocalDate orderDate = LocalDate.now();
        PurchaseOrder po = newHeader(poNumber, supplier, orderDate, orderDate.plusDays(7), notes);
        for (Allocation allocation : allocations) {
            addLine(po, allocation.offer(), allocation.quantity(), allocation.offer().getUnitPrice());
        }
        return saveWithTotal(po);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderById(Long id) {
        return mapToResponse(getPurchaseOrderEntity(id));
    }

    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderByPoNumber(String poNumber) {
        PurchaseOrder po = purchaseOrderRepository.findByPoNumber(poNumber)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "poNumber", poNumber));
        return mapToResponse(po);
    }

    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> getAllPurchaseOrders() {
        return purchaseOrderRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /** Purchase orders placed with one supplier, newest first (supplier portal). */
    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> getPurchaseOrdersForSupplier(Long supplierId) {
        return purchaseOrderRepository.findBySupplierId(supplierId, NEWEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * One purchase order, only if it was placed with the given supplier. Orders of other suppliers
     * are reported as not found, so their existence is not revealed.
     */
    @Transactional(readOnly = true)
    public PurchaseOrderResponse getPurchaseOrderForSupplier(Long id, Long supplierId) {
        PurchaseOrder po = purchaseOrderRepository.findByIdAndSupplierId(id, supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
        return mapToResponse(po);
    }

    /**
     * Cancels a purchase order none of whose lines has been received yet.
     *
     * @throws BusinessRuleViolationException If the order is not APPROVED or a line was received.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_CANCELLED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ': ' + #reason")
    public PurchaseOrderResponse cancelPurchaseOrder(Long id, String reason) {
        PurchaseOrder po = getPurchaseOrderEntity(id);
        if (po.getStatus() != PurchaseOrderStatus.APPROVED || po.hasReceipts()) {
            String state = po.getStatus() == PurchaseOrderStatus.APPROVED ? "partly received" : po.getStatus().name();
            throw new BusinessRuleViolationException("Only purchase orders not yet received can be cancelled; "
                    + po.getPoNumber() + " is " + state + ".");
        }
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setCancellationReason(reason.trim());
        return mapToResponse(purchaseOrderRepository.save(po));
    }

    // ------------------------------------------------------------------ module API for other modules

    /** Quantity of a chemical ordered from suppliers but not yet received (open purchase orders). */
    @Transactional(readOnly = true)
    public BigDecimal getOpenOrderedQuantity(Long productId) {
        return purchaseOrderRepository.sumOutstandingQuantity(productId, PurchaseOrderStatus.APPROVED);
    }

    @Transactional(readOnly = true)
    public PurchaseOrder getPurchaseOrderEntity(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
    }

    /** Records goods received against a line; the order becomes RECEIVED once every line is. */
    @Transactional
    public void recordLineReceived(PurchaseOrder po, PurchaseOrderLine line, BigDecimal quantity) {
        line.setReceivedQuantity(line.getReceivedQuantity().add(quantity));
        if (po.isFullyReceived()) {
            po.setStatus(PurchaseOrderStatus.RECEIVED);
        }
        purchaseOrderRepository.save(po);
    }

    /** Next readable number for automatic and unnamed orders, e.g. PO-2026-000042. */
    @Transactional
    public String nextPoNumber() {
        return String.format("PO-%d-%06d", LocalDate.now().getYear(), purchaseOrderRepository.nextPoNumberSequence());
    }

    // ------------------------------------------------------------------ internals

    private static PurchaseOrder newHeader(String poNumber, Supplier supplier, LocalDate orderDate,
                                           LocalDate expectedDeliveryDate, String notes) {
        return PurchaseOrder.builder()
                .poNumber(poNumber)
                .supplier(supplier)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(PurchaseOrderStatus.APPROVED)
                .currency("INR")
                .notes(notes)
                .totalAmount(BigDecimal.ZERO)
                .build();
    }

    private static void addLine(PurchaseOrder po, SupplierProduct offer, BigDecimal quantity, BigDecimal unitPrice) {
        po.addLine(PurchaseOrderLine.builder()
                .product(offer.getProduct())
                .orderedQuantity(quantity)
                .unit(offer.getProduct().getUnitOfMeasure())
                .unitPrice(unitPrice)
                .lineAmount(quantity.multiply(unitPrice))
                .build());
    }

    private PurchaseOrder saveWithTotal(PurchaseOrder po) {
        po.setTotalAmount(po.getLines().stream().map(PurchaseOrderLine::getLineAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        return purchaseOrderRepository.save(po);
    }

    private PurchaseOrderResponse mapToResponse(PurchaseOrder po) {
        List<PurchaseOrderResponse.Line> lines = po.getLines().stream()
                .map(l -> PurchaseOrderResponse.Line.builder()
                        .id(l.getId())
                        .lineNumber(l.getLineNumber())
                        .productId(l.getProduct().getId())
                        .productCode(l.getProduct().getCode())
                        .productName(l.getProduct().getName())
                        .orderedQuantity(l.getOrderedQuantity())
                        .receivedQuantity(l.getReceivedQuantity())
                        .unit(l.getUnit())
                        .unitPrice(l.getUnitPrice())
                        .lineAmount(l.getLineAmount())
                        .fullyReceived(l.isFullyReceived())
                        .build())
                .toList();
        PurchaseOrderResponse.Line single = lines.size() == 1 ? lines.get(0) : null;

        return PurchaseOrderResponse.builder()
                .id(po.getId())
                .poNumber(po.getPoNumber())
                .supplierCode(po.getSupplier().getSupplierCode())
                .totalAmount(po.getTotalAmount())
                .status(po.getStatus())
                .orderDate(po.getOrderDate())
                .expectedDeliveryDate(po.getExpectedDeliveryDate())
                .currency(po.getCurrency())
                .notes(po.getNotes())
                .createdAt(po.getCreatedAt())
                .cancellationReason(po.getCancellationReason())
                .lineCount(lines.size())
                .lines(lines)
                // Legacy single-product fields, kept for existing clients (single-line orders only).
                .productCode(single != null ? single.getProductCode() : null)
                .productName(single != null ? single.getProductName() : null)
                .orderedQuantity(single != null ? single.getOrderedQuantity() : null)
                .unit(single != null ? single.getUnit() : null)
                .unitPrice(single != null ? single.getUnitPrice() : null)
                .build();
    }
}
