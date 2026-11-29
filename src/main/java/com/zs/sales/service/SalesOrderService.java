package com.zs.sales.service;

import com.zs.audit.Audited;
import com.zs.common.dto.OrderLineRequest;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.dto.RealizedProfit;
import com.zs.costing.service.ProfitCalculationService;
import com.zs.customer.model.Customer;
import com.zs.customer.service.CustomerService;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.FifoLots;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.LotAllocation;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.event.SalesOrderCancelledEvent;
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.repository.SalesOrderLineRepository;
import com.zs.sales.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Customer sales orders: a header with one line per chemical. Intake projects each line's cost from
 * current stock; dispatch consumes released lots FIFO per line and records the realized cost.
 */
@Service
@RequiredArgsConstructor
public class SalesOrderService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "id");

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderLineRepository salesOrderLineRepository;
    private final CustomerService customerService;
    private final ProductService productService;
    private final InventoryStockService inventoryStockService;
    private final ProfitCalculationService profitCalculationService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Creates a CONFIRMED sales order with one or more lines and projected costs.
     *
     * @throws DuplicateResourceException If orderNumber is already registered.
     * @throws ResourceNotFoundException  If the customer or a product does not exist.
     * @throws InvalidRequestException    If the customer or a product is inactive.
     */
    @Transactional
    @Audited(action = "SALES_ORDER_CREATED", entityType = "SalesOrder",
            details = "#result.orderNumber + ' for ' + #result.customerCode + ': ' + #result.lineCount + ' line(s), total ' + #result.totalAmount")
    public SalesOrderResponse createSalesOrder(SalesOrderRequest request) {
        String orderNumber = (request.getOrderNumber() != null && !request.getOrderNumber().isBlank())
                ? request.getOrderNumber().trim().toUpperCase()
                : nextOrderNumber();
        if (salesOrderRepository.existsByOrderNumber(orderNumber)) {
            throw new DuplicateResourceException("SalesOrder", "orderNumber", orderNumber);
        }

        Customer customer = customerService.getCustomerEntity(request.getCustomerId());
        if (!Boolean.TRUE.equals(customer.getIsActive())) {
            throw new InvalidRequestException("Customer " + customer.getCustomerCode() + " is inactive.");
        }

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        SalesOrder order = SalesOrder.builder()
                .orderNumber(orderNumber)
                .customer(customer)
                .orderDate(orderDate)
                .expectedDeliveryDate(request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7))
                .status(SalesOrderStatus.CONFIRMED)
                .currency("INR")
                .shippingAddress(customer.getAddress())
                .notes(request.getNotes())
                .totalAmount(BigDecimal.ZERO)
                .build();

        for (OrderLineRequest lineRequest : request.normalizedLines()) {
            Product product = productService.getProductEntity(lineRequest.getProductId());
            if (!Boolean.TRUE.equals(product.getIsActive())) {
                throw new InvalidRequestException("Product " + product.getCode() + " is inactive and cannot be ordered.");
            }
            ProfitCalculationResponse projection = profitCalculationService.computeProfit(
                    product, lineRequest.getOrderedQuantity(), lineRequest.getUnitPrice());
            order.addLine(SalesOrderLine.builder()
                    .product(product)
                    .orderedQuantity(lineRequest.getOrderedQuantity())
                    .unit(lineRequest.getUnit() != null ? lineRequest.getUnit() : product.getUnitOfMeasure())
                    .unitPrice(lineRequest.getUnitPrice())
                    .lineAmount(lineRequest.getOrderedQuantity().multiply(lineRequest.getUnitPrice()))
                    .unitCost(projection.getBlendedUnitCost())
                    .lineCost(projection.getTotalCogs())
                    .build());
        }
        applyTotals(order);
        return mapToResponse(salesOrderRepository.save(order), null);
    }

    @Transactional(readOnly = true)
    public SalesOrderResponse getSalesOrderById(Long id) {
        return mapWithLiveProjection(getSalesOrderEntity(id));
    }

    @Transactional(readOnly = true)
    public SalesOrderResponse getSalesOrderByOrderNumber(String orderNumber) {
        SalesOrder salesOrder = salesOrderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "orderNumber", orderNumber));
        return mapWithLiveProjection(salesOrder);
    }

    /**
     * All sales orders. Open orders show a live cost projection; stock is loaded once per product
     * (not once per order), so the cost of this call grows with products, not orders.
     */
    @Transactional(readOnly = true)
    public List<SalesOrderResponse> getAllSalesOrders() {
        List<SalesOrder> orders = salesOrderRepository.findAll(OLDEST_FIRST);
        Set<Long> openProductIds = orders.stream()
                .filter(SalesOrderService::isOpen)
                .flatMap(o -> o.getLines().stream())
                .map(l -> l.getProduct().getId())
                .collect(Collectors.toSet());
        Map<Long, FifoLots> stock = inventoryStockService.getFifoLots(openProductIds);
        return orders.stream()
                .map(o -> mapToResponse(o, isOpen(o) ? projectLines(o, stock) : null))
                .collect(Collectors.toList());
    }

    /**
     * Dispatches every line of a confirmed order: consumes released lots FIFO per line (row-locked,
     * so concurrent dispatches cannot use the same stock), records exact lot allocations and the
     * realized cost.
     *
     * @throws BusinessRuleViolationException If the order is not CONFIRMED or any line lacks released stock.
     */
    @Transactional
    @Audited(action = "SALES_ORDER_DELIVERED", entityType = "SalesOrder",
            details = "#result.orderNumber + ': realized cost ' + #result.totalCost + ', profit ' + #result.grossProfit")
    public SalesOrderResponse deliverSalesOrder(Long id) {
        SalesOrder salesOrder = getSalesOrderEntity(id);
        if (salesOrder.getStatus() == SalesOrderStatus.DELIVERED) {
            throw new BusinessRuleViolationException("Sales order " + salesOrder.getOrderNumber() + " is already delivered.");
        }
        if (salesOrder.getStatus() == SalesOrderStatus.CANCELLED) {
            throw new BusinessRuleViolationException("Cannot deliver cancelled sales order " + salesOrder.getOrderNumber());
        }

        // Lock every line's stock first (in product-id order, so two orders can never deadlock),
        // and verify all lines can be fulfilled before consuming anything.
        List<SalesOrderLine> lines = salesOrder.getLines().stream()
                .sorted(Comparator.comparing(l -> l.getProduct().getId()))
                .toList();
        Map<SalesOrderLine, List<MaterialLot>> lockedLots = new LinkedHashMap<>();
        for (SalesOrderLine line : lines) {
            List<MaterialLot> released = inventoryStockService.lockReleasedLotsFifo(line.getProduct().getId());
            BigDecimal available = released.stream().map(MaterialLot::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (available.compareTo(line.getOrderedQuantity()) < 0) {
                throw new BusinessRuleViolationException(String.format(
                        "Insufficient released stock to dispatch order %s (%s). Required: %s %s, Available: %s %s. Complete QC release first.",
                        salesOrder.getOrderNumber(), line.getProduct().getCode(), line.getOrderedQuantity(), line.getUnit(),
                        available, line.getUnit()));
            }
            lockedLots.put(line, released);
        }

        lockedLots.forEach((line, released) -> {
            List<LotAllocation> allocations = inventoryStockService.consumeFifo(
                    released, line.getOrderedQuantity(), line.getId(), salesOrder.getOrderNumber());
            RealizedProfit realized = profitCalculationService.computeRealizedProfit(
                    line.getProduct(), line.getOrderedQuantity(), line.getLineAmount(), allocations);
            line.setUnitCost(realized.unitCost());
            line.setLineCost(realized.totalCost());
        });

        applyTotals(salesOrder);
        salesOrder.setStatus(SalesOrderStatus.DELIVERED);
        SalesOrder saved = salesOrderRepository.save(salesOrder);
        eventPublisher.publishEvent(new SalesOrderDeliveredEvent(saved.getId(), saved.getOrderNumber()));
        return mapToResponse(saved, null);
    }

    /**
     * Cancels a confirmed (not yet delivered) order. Its material requirements are released; purchase
     * orders already placed are kept and can be cancelled separately.
     *
     * @throws BusinessRuleViolationException If the order is not CONFIRMED.
     */
    @Transactional
    @Audited(action = "SALES_ORDER_CANCELLED", entityType = "SalesOrder",
            details = "#result.orderNumber + ': ' + #reason")
    public SalesOrderResponse cancelSalesOrder(Long id, String reason) {
        SalesOrder order = getSalesOrderEntity(id);
        if (order.getStatus() != SalesOrderStatus.CONFIRMED) {
            throw new BusinessRuleViolationException("Only confirmed orders can be cancelled; "
                    + order.getOrderNumber() + " is " + order.getStatus() + ".");
        }
        order.setStatus(SalesOrderStatus.CANCELLED);
        order.setCancellationReason(reason.trim());
        SalesOrder saved = salesOrderRepository.save(order);
        eventPublisher.publishEvent(new SalesOrderCancelledEvent(saved.getId(), saved.getOrderNumber(), saved.getCancellationReason()));
        return mapToResponse(saved, null);
    }

    // ------------------------------------------------------------------ module API for other modules

    @Transactional(readOnly = true)
    public SalesOrder getSalesOrderEntity(Long id) {
        return salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", id));
    }

    /** All sales order entities with customer and lines loaded, for other modules' reporting. */
    @Transactional(readOnly = true)
    public List<SalesOrder> getAllSalesOrderEntities() {
        return salesOrderRepository.findAll(OLDEST_FIRST);
    }

    /** One customer's orders, newest first (customer portal). */
    @Transactional(readOnly = true)
    public List<SalesOrder> getOrdersForCustomer(Long customerId) {
        return salesOrderRepository.findByCustomerId(customerId, NEWEST_FIRST);
    }

    /** Quantity of a chemical demanded by confirmed (not yet delivered) sales orders. */
    @Transactional(readOnly = true)
    public BigDecimal getOpenDemandQuantity(Long productId) {
        return salesOrderRepository.sumOrderedQuantity(productId, SalesOrderStatus.CONFIRMED);
    }

    /** Order lines by id with their orders, for traceability views (e.g. which orders consumed a lot). */
    @Transactional(readOnly = true)
    public Map<Long, SalesOrderLine> getLinesById(Collection<Long> lineIds) {
        if (lineIds.isEmpty()) {
            return Map.of();
        }
        return salesOrderLineRepository.findByIdIn(lineIds).stream()
                .collect(Collectors.toMap(SalesOrderLine::getId, l -> l));
    }

    /** Next readable number for unnamed orders, e.g. SO-2026-000042. */
    @Transactional
    public String nextOrderNumber() {
        return String.format("SO-%d-%06d", LocalDate.now().getYear(), salesOrderRepository.nextOrderNumberSequence());
    }

    // ------------------------------------------------------------------ internals

    /** Open orders (confirmed, not delivered or cancelled) show a live cost projection. */
    private static boolean isOpen(SalesOrder order) {
        return order.getStatus() == SalesOrderStatus.CONFIRMED;
    }

    /** Header totals = sum of the lines; margin on revenue. */
    private static void applyTotals(SalesOrder order) {
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        for (SalesOrderLine line : order.getLines()) {
            revenue = revenue.add(line.getLineAmount());
            cost = cost.add(line.getLineCost() != null ? line.getLineCost() : BigDecimal.ZERO);
        }
        BigDecimal profit = revenue.subtract(cost);
        order.setTotalAmount(revenue);
        order.setTotalCost(cost);
        order.setGrossProfit(profit);
        order.setProfitMarginPercentage(ProfitCalculationService.marginPercent(profit, revenue));
    }

    private SalesOrderResponse mapWithLiveProjection(SalesOrder order) {
        if (!isOpen(order)) {
            return mapToResponse(order, null);
        }
        Set<Long> productIds = order.getLines().stream().map(l -> l.getProduct().getId()).collect(Collectors.toSet());
        return mapToResponse(order, projectLines(order, inventoryStockService.getFifoLots(productIds)));
    }

    private Map<Long, ProfitCalculationResponse> projectLines(SalesOrder order, Map<Long, FifoLots> stock) {
        Map<Long, ProfitCalculationResponse> projections = new HashMap<>();
        for (SalesOrderLine line : order.getLines()) {
            projections.put(line.getId(), profitCalculationService.computeProfit(line.getProduct(), line.getOrderedQuantity(),
                    line.getUnitPrice(), stock.getOrDefault(line.getProduct().getId(), FifoLots.EMPTY)));
        }
        return projections;
    }

    /**
     * @param projections live cost projection per line id for an open order, or {@code null} to use
     *                    the stored figures (delivered or cancelled orders)
     */
    private SalesOrderResponse mapToResponse(SalesOrder order, Map<Long, ProfitCalculationResponse> projections) {
        BigDecimal totalCost = BigDecimal.ZERO;
        List<SalesOrderResponse.Line> lines = new ArrayList<>();
        for (SalesOrderLine l : order.getLines()) {
            ProfitCalculationResponse p = projections != null ? projections.get(l.getId()) : null;
            BigDecimal unitCost = p != null ? p.getBlendedUnitCost() : l.getUnitCost();
            BigDecimal lineCost = p != null ? p.getTotalCogs() : l.getLineCost();
            totalCost = totalCost.add(lineCost != null ? lineCost : BigDecimal.ZERO);
            lines.add(SalesOrderResponse.Line.builder()
                    .id(l.getId())
                    .lineNumber(l.getLineNumber())
                    .productId(l.getProduct().getId())
                    .productCode(l.getProduct().getCode())
                    .productName(l.getProduct().getName())
                    .orderedQuantity(l.getOrderedQuantity())
                    .unit(l.getUnit())
                    .unitPrice(l.getUnitPrice())
                    .lineAmount(l.getLineAmount())
                    .unitCost(unitCost)
                    .lineCost(lineCost)
                    .grossProfit(lineCost != null ? l.getLineAmount().subtract(lineCost) : null)
                    .build());
        }

        BigDecimal revenue = order.getTotalAmount();
        BigDecimal grossProfit = projections != null ? revenue.subtract(totalCost) : order.getGrossProfit();
        BigDecimal margin = projections != null
                ? ProfitCalculationService.marginPercent(grossProfit, revenue)
                : order.getProfitMarginPercentage();
        SalesOrderResponse.Line single = lines.size() == 1 ? lines.get(0) : null;

        return SalesOrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .cancellationReason(order.getCancellationReason())
                .totalAmount(revenue)
                .totalCost(projections != null ? totalCost : order.getTotalCost())
                .grossProfit(grossProfit)
                .profitMarginPercentage(margin)
                .lineCount(lines.size())
                .lines(lines)
                // Legacy single-product fields, kept for existing clients (single-line orders only).
                .productCode(single != null ? single.getProductCode() : null)
                .orderedQuantity(single != null ? single.getOrderedQuantity() : null)
                .unit(single != null ? single.getUnit() : null)
                .unitPrice(single != null ? single.getUnitPrice() : null)
                .unitCost(single != null ? single.getUnitCost() : null)
                .build();
    }
}
