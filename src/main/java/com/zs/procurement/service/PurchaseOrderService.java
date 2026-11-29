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
import com.zs.procurement.event.PurchaseOrderEvent;
import com.zs.procurement.event.PurchaseOrderEvent.Type;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.procurement.service.SourcingPlanner.Allocation;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Purchase orders: a header (supplier, dates, status) with one line per chemical. Every line must be
 * in the supplier's catalog and within its maximum supply.
 * <p>
 * A new order is SENT to the supplier, who accepts it (with a delivery date) or rejects it (with a
 * reason) in the supplier portal, and later marks it shipped. Goods may arrive in several
 * deliveries; the order is PARTIALLY_RECEIVED until every line is in full, then RECEIVED.
 * Each change publishes a {@link PurchaseOrderEvent} (used to email the people involved).
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierService supplierService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * Creates a purchase order with one or more lines and sends it to the supplier.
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
                request.getNotes(), null);

        for (OrderLineRequest line : request.normalizedLines()) {
            SupplierProduct offer = supplierService.requireOffer(supplier.getId(), line.getProductId(), line.getOrderedQuantity());
            addLine(po, offer, line.getOrderedQuantity(), line.getUnitPrice());
        }
        return mapToResponse(place(po));
    }

    /**
     * Places one automatic purchase order with a supplier, one line per chemical, at the supplier's
     * catalog prices. Used by procurement planning when a sales order creates shortages.
     *
     * @param sourceSalesOrderId the sales order whose shortage this covers (null if none)
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_AUTO_PLACED", entityType = "PurchaseOrder",
            details = "#poNumber + ' to ' + #supplier.supplierCode + ': ' + #allocations.size() + ' line(s), total ' + #result.totalAmount")
    public PurchaseOrder createFromOffers(Supplier supplier, List<Allocation> allocations, String poNumber, String notes,
                                          Long sourceSalesOrderId) {
        LocalDate orderDate = today();
        PurchaseOrder po = newHeader(poNumber, supplier, orderDate, orderDate.plusDays(7), notes, sourceSalesOrderId);
        for (Allocation allocation : allocations) {
            addLine(po, allocation.offer(), allocation.quantity(), allocation.offer().getUnitPrice());
        }
        return place(po);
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
     * @throws BusinessRuleViolationException If the order has already shipped, been received or answered with a rejection.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_CANCELLED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ': ' + #reason")
    public PurchaseOrderResponse cancelPurchaseOrder(Long id, String reason) {
        PurchaseOrder po = getPurchaseOrderEntity(id);
        po.cancel(reason);
        return mapToResponse(saveAndPublish(po, Type.CANCELLED));
    }

    /**
     * Records the supplier's acceptance on its behalf (for example agreed by phone).
     *
     * @throws BusinessRuleViolationException If the order is not waiting for an answer, or the date is in the past.
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_ACCEPTED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ' accepted for ' + #result.supplierCode + ' (recorded by staff), delivery ' + #deliveryDate")
    public PurchaseOrderResponse acceptOnBehalfOfSupplier(Long id, LocalDate deliveryDate, String note) {
        PurchaseOrder po = getPurchaseOrderEntity(id);
        po.accept(deliveryDate, note, today(), now());
        return mapToResponse(saveAndPublish(po, Type.ACCEPTED));
    }

    // ------------------------------------------------------------------ supplier answers (supplier portal)

    /** The supplier accepts one of its orders and commits to a delivery date. */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_ACCEPTED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ' accepted by ' + #result.supplierCode + ', delivery ' + #deliveryDate")
    public PurchaseOrderResponse acceptBySupplier(Long id, Long supplierId, LocalDate deliveryDate, String note) {
        PurchaseOrder po = getForSupplier(id, supplierId);
        po.accept(deliveryDate, note, today(), now());
        return mapToResponse(saveAndPublish(po, Type.ACCEPTED));
    }

    /**
     * The supplier declines one of its orders. The caller is responsible for re-sourcing the
     * quantity elsewhere (see {@code ProcurementPlanningService#resourceAfterRejection}).
     */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_REJECTED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ' rejected by ' + #result.supplierCode + ': ' + #reason")
    public PurchaseOrderResponse rejectBySupplier(Long id, Long supplierId, String reason) {
        PurchaseOrder po = getForSupplier(id, supplierId);
        po.reject(reason, now());
        return mapToResponse(saveAndPublish(po, Type.REJECTED));
    }

    /** The supplier has dispatched the goods of an accepted order. */
    @Transactional
    @Audited(action = "PURCHASE_ORDER_SHIPPED", entityType = "PurchaseOrder",
            details = "#result.poNumber + ' shipped by ' + #result.supplierCode + (#reference != null ? ' (' + #reference + ')' : '')")
    public PurchaseOrderResponse markShippedBySupplier(Long id, Long supplierId, String reference, String note) {
        PurchaseOrder po = getForSupplier(id, supplierId);
        po.markShipped(reference, note, now());
        return mapToResponse(saveAndPublish(po, Type.SHIPPED));
    }

    // ------------------------------------------------------------------ module API for other modules

    /** Quantity of a chemical ordered from suppliers but not yet received (open purchase orders). */
    @Transactional(readOnly = true)
    public BigDecimal getOpenOrderedQuantity(Long productId) {
        return purchaseOrderRepository.sumOutstandingQuantity(productId, PurchaseOrderStatus.OPEN);
    }

    /**
     * Suppliers that have already declined this chemical: on any rejected order for the same sales
     * order, or on the given rejected order itself (manual orders have no sales order).
     */
    @Transactional(readOnly = true)
    public Set<Long> getSuppliersThatRejected(PurchaseOrder rejected, Long productId) {
        Set<Long> suppliers = new HashSet<>();
        suppliers.add(rejected.getSupplier().getId());
        if (rejected.getSourceSalesOrderId() != null) {
            suppliers.addAll(purchaseOrderRepository.findSupplierIdsWithStatusForSalesOrderAndProduct(
                    rejected.getSourceSalesOrderId(), productId, PurchaseOrderStatus.REJECTED));
        }
        return suppliers;
    }

    /** Next free automatic number for a sales order's purchase orders: PO-AUTO-&lt;salesOrderId&gt;-&lt;n&gt;. */
    @Transactional(readOnly = true)
    public String nextAutoPoNumber(Long salesOrderId) {
        int n = 1;
        while (purchaseOrderRepository.existsByPoNumber(String.format("PO-AUTO-%d-%d", salesOrderId, n))) {
            n++;
        }
        return String.format("PO-AUTO-%d-%d", salesOrderId, n);
    }

    @Transactional(readOnly = true)
    public PurchaseOrder getPurchaseOrderEntity(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
    }

    /** Records goods received against a line (possibly part of it); see {@link PurchaseOrder#receive}. */
    @Transactional
    public void recordLineReceived(PurchaseOrder po, PurchaseOrderLine line, BigDecimal quantity) {
        po.receive(line, quantity);
        purchaseOrderRepository.save(po);
    }

    /** Next readable number for automatic and unnamed orders, e.g. PO-2026-000042. */
    @Transactional
    public String nextPoNumber() {
        return String.format("PO-%d-%06d", today().getYear(), purchaseOrderRepository.nextPoNumberSequence());
    }

    // ------------------------------------------------------------------ internals

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private PurchaseOrder getForSupplier(Long id, Long supplierId) {
        return purchaseOrderRepository.findByIdAndSupplierId(id, supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", id));
    }

    private static PurchaseOrder newHeader(String poNumber, Supplier supplier, LocalDate orderDate,
                                           LocalDate expectedDeliveryDate, String notes, Long sourceSalesOrderId) {
        return PurchaseOrder.builder()
                .poNumber(poNumber)
                .supplier(supplier)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(PurchaseOrderStatus.SENT)
                .currency("INR")
                .notes(notes)
                .sourceSalesOrderId(sourceSalesOrderId)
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

    /** Saves a new order and announces it (the supplier is emailed after commit). */
    private PurchaseOrder place(PurchaseOrder po) {
        po.recalculateTotal();
        return saveAndPublish(po, Type.PLACED);
    }

    private PurchaseOrder saveAndPublish(PurchaseOrder po, Type type) {
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        eventPublisher.publishEvent(new PurchaseOrderEvent(saved.getId(), type));
        return saved;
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
                        .outstandingQuantity(l.outstandingQuantity())
                        .fullyReceived(l.isFullyReceived())
                        .build())
                .toList();
        PurchaseOrderResponse.Line single = lines.size() == 1 ? lines.get(0) : null;

        return PurchaseOrderResponse.builder()
                .id(po.getId())
                .poNumber(po.getPoNumber())
                .supplierId(po.getSupplier().getId())
                .supplierCode(po.getSupplier().getSupplierCode())
                .supplierName(po.getSupplier().getName())
                .totalAmount(po.getTotalAmount())
                .status(po.getStatus())
                .orderDate(po.getOrderDate())
                .expectedDeliveryDate(po.getExpectedDeliveryDate())
                .currency(po.getCurrency())
                .notes(po.getNotes())
                .createdAt(po.getCreatedAt())
                .cancellationReason(po.getCancellationReason())
                .sourceSalesOrderId(po.getSourceSalesOrderId())
                .supplierNote(po.getSupplierNote())
                .rejectionReason(po.getRejectionReason())
                .acceptedAt(po.getAcceptedAt())
                .rejectedAt(po.getRejectedAt())
                .shippedAt(po.getShippedAt())
                .shipmentReference(po.getShipmentReference())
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
