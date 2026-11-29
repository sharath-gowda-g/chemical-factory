package com.zs.sales.service;

import com.zs.sales.event.SalesOrderCancelledEvent;
import com.zs.common.exception.InvalidRequestException;
import com.zs.audit.Audited;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.common.exception.DuplicateResourceException;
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
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for customer sales orders: intake with projected
 * costing, and FIFO dispatch with realized costing.
 */
@Service
@RequiredArgsConstructor
public class SalesOrderService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final SalesOrderRepository salesOrderRepository;
    private final CustomerService customerService;
    private final ProductService productService;
    private final InventoryStockService inventoryStockService;
    private final ProfitCalculationService profitCalculationService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Creates and calculates a new Sales Order within a transaction.
     *
     * @param request The sales order request payload.
     * @return Created SalesOrderResponse.
     * @throws DuplicateResourceException If orderNumber is already registered.
     * @throws ResourceNotFoundException  If customerId or productId is invalid.
     */
    @Transactional
    @Audited(action = "SALES_ORDER_CREATED", entityType = "SalesOrder",
            details = "#result.orderNumber + ': ' + #result.orderedQuantity + ' ' + #result.unit + ' ' + #result.productCode"
                    + " + ' for ' + #result.customerCode + ' @ ' + #result.unitPrice")
    public SalesOrderResponse createSalesOrder(SalesOrderRequest request) {
        String orderNumber = (request.getOrderNumber() != null && !request.getOrderNumber().isBlank())
                ? request.getOrderNumber().trim().toUpperCase()
                : "SO-" + System.currentTimeMillis();

        if (salesOrderRepository.existsByOrderNumber(orderNumber)) {
            throw new DuplicateResourceException("SalesOrder", "orderNumber", orderNumber);
        }

        Customer customer = customerService.getCustomerEntity(request.getCustomerId());
        Product product = productService.getProductEntity(request.getProductId());
        if (!Boolean.TRUE.equals(customer.getIsActive())) {
            throw new InvalidRequestException("Customer " + customer.getCustomerCode() + " is inactive.");
        }
        if (!Boolean.TRUE.equals(product.getIsActive())) {
            throw new InvalidRequestException("Product " + product.getCode() + " is inactive and cannot be ordered.");
        }

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        LocalDate expectedDeliveryDate = request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7);

        BigDecimal totalAmount = request.getOrderedQuantity().multiply(request.getUnitPrice());
        ProfitCalculationResponse projection = profitCalculationService.computeProfit(
                product, request.getOrderedQuantity(), request.getUnitPrice());

        SalesOrder salesOrder = SalesOrder.builder()
                .orderNumber(orderNumber)
                .customer(customer)
                .product(product)
                .orderedQuantity(request.getOrderedQuantity())
                .unit(request.getUnit() != null ? request.getUnit() : product.getUnitOfMeasure())
                .unitPrice(request.getUnitPrice())
                .totalAmount(totalAmount)
                .unitCost(projection.getBlendedUnitCost())
                .totalCost(projection.getTotalCogs())
                .grossProfit(projection.getTotalGrossProfit())
                .profitMarginPercentage(projection.getProfitMarginPercentage())
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(SalesOrderStatus.CONFIRMED)
                .currency("INR")
                .shippingAddress(customer.getAddress())
                .notes(request.getNotes())
                .build();

        SalesOrder saved = salesOrderRepository.save(salesOrder);
        return mapToResponse(saved, projection);
    }

    /**
     * Looks up a sales order by database ID.
     *
     * @param id The sales order database ID.
     * @return SalesOrderResponse.
     * @throws ResourceNotFoundException If sales order not found.
     */
    @Transactional(readOnly = true)
    public SalesOrderResponse getSalesOrderById(Long id) {
        return mapToResponse(getSalesOrderEntity(id));
    }

    /**
     * Looks up a sales order by order number.
     *
     * @param orderNumber The unique order number string.
     * @return SalesOrderResponse.
     * @throws ResourceNotFoundException If sales order not found.
     */
    @Transactional(readOnly = true)
    public SalesOrderResponse getSalesOrderByOrderNumber(String orderNumber) {
        SalesOrder salesOrder = salesOrderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "orderNumber", orderNumber));
        return mapToResponse(salesOrder);
    }

    /**
     * Returns all sales orders. Open orders show a live cost projection; stock is loaded once per
     * product (not once per order) so the cost of this call grows with products, not orders.
     *
     * @return List of SalesOrderResponses.
     */
    @Transactional(readOnly = true)
    public List<SalesOrderResponse> getAllSalesOrders() {
        List<SalesOrder> orders = salesOrderRepository.findAll(OLDEST_FIRST);
        Set<Long> openProductIds = orders.stream()
                .filter(SalesOrderService::isOpen)
                .map(o -> o.getProduct().getId())
                .collect(Collectors.toSet());
        Map<Long, FifoLots> stock = inventoryStockService.getFifoLots(openProductIds);

        return orders.stream()
                .map(o -> isOpen(o)
                        ? mapToResponse(o, project(o, stock.getOrDefault(o.getProduct().getId(), FifoLots.EMPTY)))
                        : mapToResponse(o, null))
                .collect(Collectors.toList());
    }

    /**
     * Fulfills and dispatches a sales order.
     * Consumes physical inventory from released chemical lots using FIFO, and records the actual
     * landed Cost of Goods Sold (COGS) and realized gross profit.
     * <p>
     * The product's released lots are row-locked for the duration of the transaction, so concurrent
     * dispatches cannot consume the same stock.
     *
     * @param id The sales order database ID.
     * @return Updated SalesOrderResponse with DELIVERED status.
     * @throws ResourceNotFoundException      If sales order is not found.
     * @throws BusinessRuleViolationException If the order is delivered/cancelled or stock is insufficient.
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

        Product product = salesOrder.getProduct();
        BigDecimal required = salesOrder.getOrderedQuantity();

        List<MaterialLot> releasedLots = inventoryStockService.lockReleasedLotsFifo(product.getId());
        BigDecimal totalAvailable = releasedLots.stream()
                .map(MaterialLot::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalAvailable.compareTo(required) < 0) {
            throw new BusinessRuleViolationException(String.format(
                    "Insufficient released stock to dispatch order %s. Required: %s %s, Available: %s %s. Complete QC release first.",
                    salesOrder.getOrderNumber(), required, salesOrder.getUnit(), totalAvailable, salesOrder.getUnit()
            ));
        }

        List<LotAllocation> allocations = inventoryStockService.consumeFifo(releasedLots, required, salesOrder.getOrderNumber());
        RealizedProfit realized = profitCalculationService.computeRealizedProfit(
                product, required, salesOrder.getTotalAmount(), allocations);

        salesOrder.setTotalCost(realized.totalCost());
        salesOrder.setUnitCost(realized.unitCost());
        salesOrder.setGrossProfit(realized.grossProfit());
        salesOrder.setProfitMarginPercentage(realized.profitMarginPercentage());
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

    /**
     * Loads a sales order entity for use by other modules (costing, MRP).
     *
     * @throws ResourceNotFoundException If sales order not found.
     */
    @Transactional(readOnly = true)
    public SalesOrder getSalesOrderEntity(Long id) {
        return salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", id));
    }

    /** Quantity of a chemical demanded by confirmed (not yet delivered) sales orders. */
    @Transactional(readOnly = true)
    public BigDecimal getOpenDemandQuantity(Long productId) {
        return salesOrderRepository.sumOrderedQuantity(productId, SalesOrderStatus.CONFIRMED);
    }

    /** All sales order entities with customer and product loaded, for other modules' reporting. */
    @Transactional(readOnly = true)
    public List<SalesOrder> getAllSalesOrderEntities() {
        return salesOrderRepository.findAll(OLDEST_FIRST);
    }

    // ------------------------------------------------------------------ mapping

    /** Open orders (confirmed, not delivered or cancelled) show a live cost projection. */
    private static boolean isOpen(SalesOrder order) {
        return order.getStatus() == SalesOrderStatus.CONFIRMED;
    }

    private ProfitCalculationResponse project(SalesOrder order, FifoLots stock) {
        return profitCalculationService.computeProfit(order.getProduct(), order.getOrderedQuantity(), order.getUnitPrice(), stock);
    }

    /** Maps an order; open orders get a live FIFO cost projection, delivered and cancelled orders keep stored figures. */
    private SalesOrderResponse mapToResponse(SalesOrder order) {
        ProfitCalculationResponse projection = isOpen(order)
                ? profitCalculationService.computeProfit(order.getProduct(), order.getOrderedQuantity(), order.getUnitPrice())
                : null;
        return mapToResponse(order, projection);
    }

    /**
     * @param projection live cost projection for an open order, or {@code null} to use the stored
     *                   (realized) figures of a delivered order
     */
    private SalesOrderResponse mapToResponse(SalesOrder order, ProfitCalculationResponse projection) {
        BigDecimal unitCost = order.getUnitCost();
        BigDecimal totalCost = order.getTotalCost();
        BigDecimal grossProfit = order.getGrossProfit();
        BigDecimal profitMarginPercentage = order.getProfitMarginPercentage();

        if (projection != null) {
            unitCost = projection.getBlendedUnitCost();
            totalCost = projection.getTotalCogs();
            grossProfit = projection.getTotalGrossProfit();
            profitMarginPercentage = projection.getProfitMarginPercentage();
        }

        return SalesOrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .productCode(order.getProduct().getCode())
                .orderedQuantity(order.getOrderedQuantity())
                .unit(order.getUnit())
                .unitPrice(order.getUnitPrice())
                .totalAmount(order.getTotalAmount())
                .unitCost(unitCost)
                .totalCost(totalCost)
                .grossProfit(grossProfit)
                .profitMarginPercentage(profitMarginPercentage)
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .cancellationReason(order.getCancellationReason())
                .build();
    }
}
