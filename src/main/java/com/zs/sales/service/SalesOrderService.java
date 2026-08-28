package com.zs.sales.service;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import com.zs.costing.dto.ProfitCalculationResponse;
import com.zs.costing.service.ProfitCalculationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic and calculations for sales orders.
 */
@Service
@RequiredArgsConstructor
public class SalesOrderService {

    private final SalesOrderRepository salesOrderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final MaterialLotRepository materialLotRepository;
    private final ProfitCalculationService profitCalculationService;

    /**
     * Creates and calculates a new Sales Order within a transaction.
     *
     * @param request The sales order request payload.
     * @return Created SalesOrderResponse.
     * @throws DuplicateResourceException If orderNumber is already registered.
     * @throws ResourceNotFoundException  If customerId or productId is invalid.
     */
    @Transactional
    public SalesOrderResponse createSalesOrder(SalesOrderRequest request) {
        String orderNumber = (request.getOrderNumber() != null && !request.getOrderNumber().isBlank())
                ? request.getOrderNumber().trim().toUpperCase()
                : "SO-" + System.currentTimeMillis();

        if (salesOrderRepository.existsByOrderNumber(orderNumber)) {
            throw new DuplicateResourceException("SalesOrder", "orderNumber", orderNumber);
        }

        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", "id", request.getCustomerId()));

        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", request.getProductId()));

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        LocalDate expectedDeliveryDate = request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7);
        String currency = request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "INR";

        BigDecimal totalAmount = request.getOrderedQuantity().multiply(request.getUnitPrice());
        ProfitCalculationResponse profitResult = profitCalculationService.computeProfit(
                product, request.getOrderedQuantity(), request.getUnitPrice(), null, null, currency
        );

        BigDecimal unitCost = profitResult.getBlendedUnitCost();
        BigDecimal totalCost = profitResult.getTotalCogs();
        BigDecimal grossProfit = profitResult.getTotalGrossProfit();
        BigDecimal profitMarginPercentage = profitResult.getProfitMarginPercentage();

        SalesOrder salesOrder = SalesOrder.builder()
                .orderNumber(orderNumber)
                .customer(customer)
                .product(product)
                .orderedQuantity(request.getOrderedQuantity())
                .unit(request.getUnit() != null ? request.getUnit() : product.getUnitOfMeasure())
                .unitPrice(request.getUnitPrice())
                .totalAmount(totalAmount)
                .unitCost(unitCost)
                .totalCost(totalCost)
                .grossProfit(grossProfit)
                .profitMarginPercentage(profitMarginPercentage)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(SalesOrderStatus.CONFIRMED)
                .currency(currency)
                .shippingAddress(customer.getAddress())
                .notes(request.getNotes())
                .build();

        SalesOrder saved = salesOrderRepository.save(salesOrder);
        return mapToResponse(saved);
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
        SalesOrder salesOrder = salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", id));
        return mapToResponse(salesOrder);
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
     * Returns all sales orders.
     *
     * @return List of SalesOrderResponses.
     */
    @Transactional(readOnly = true)
    public List<SalesOrderResponse> getAllSalesOrders() {
        return salesOrderRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Fulfills and dispatches a confirmed sales order.
     * Consumes physical inventory from available released chemical lots using FIFO,
     * and calculates exact actual landed Cost of Goods Sold (COGS) and realized gross profit.
     *
     * @param id The sales order database ID.
     * @return Updated SalesOrderResponse with DELIVERED status.
     * @throws ResourceNotFoundException If sales order is not found.
     * @throws IllegalStateException     If order is not in CONFIRMED status or stock is insufficient.
     */
    @Transactional
    public SalesOrderResponse deliverSalesOrder(Long id) {
        SalesOrder salesOrder = salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SalesOrder", "id", id));

        if (salesOrder.getStatus() == SalesOrderStatus.DELIVERED) {
            throw new IllegalStateException("Sales order " + salesOrder.getOrderNumber() + " is already delivered.");
        }
        if (salesOrder.getStatus() == SalesOrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot deliver cancelled sales order " + salesOrder.getOrderNumber());
        }

        Product product = salesOrder.getProduct();
        BigDecimal remainingToDeduct = salesOrder.getOrderedQuantity();

        List<MaterialLot> releasedLots = materialLotRepository
                .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.RELEASED);

        BigDecimal totalAvailable = releasedLots.stream()
                .map(MaterialLot::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalAvailable.compareTo(remainingToDeduct) < 0) {
            throw new IllegalStateException(String.format(
                    "Insufficient released stock to dispatch order %s. Required: %s %s, Available: %s %s. Complete QC release first.",
                    salesOrder.getOrderNumber(), remainingToDeduct, salesOrder.getUnit(), totalAvailable, salesOrder.getUnit()
            ));
        }

        BigDecimal actualMaterialCost = BigDecimal.ZERO;

        // FIFO deduction across warehouse lots with lot-specific cost tracking
        for (MaterialLot lot : releasedLots) {
            if (remainingToDeduct.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }

            BigDecimal lotQty = lot.getQuantity();
            BigDecimal consumedFromLot = lotQty.min(remainingToDeduct);
            BigDecimal lotCost = getLotUnitCost(lot, product);
            actualMaterialCost = actualMaterialCost.add(consumedFromLot.multiply(lotCost));

            if (lotQty.compareTo(remainingToDeduct) <= 0) {
                remainingToDeduct = remainingToDeduct.subtract(lotQty);
                lot.setQuantity(BigDecimal.ZERO);
                lot.setStatus(LotStatus.CONSUMED);
                lot.setLocation("Dispatched / Consumed for " + salesOrder.getOrderNumber());
            } else {
                lot.setQuantity(lotQty.subtract(remainingToDeduct));
                remainingToDeduct = BigDecimal.ZERO;
            }
            materialLotRepository.save(lot);
        }

        BigDecimal productionProcessingCost = salesOrder.getOrderedQuantity().multiply(
                product.getProductionCost() != null ? product.getProductionCost() : BigDecimal.ZERO
        );
        BigDecimal actualTotalCost = actualMaterialCost.add(productionProcessingCost);
        BigDecimal actualUnitCost = actualTotalCost.divide(salesOrder.getOrderedQuantity(), 4, java.math.RoundingMode.HALF_UP);
        BigDecimal actualGrossProfit = salesOrder.getTotalAmount().subtract(actualTotalCost);
        BigDecimal actualMarginPct = salesOrder.getTotalAmount().compareTo(BigDecimal.ZERO) > 0
                ? actualGrossProfit.divide(salesOrder.getTotalAmount(), 4, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                : BigDecimal.ZERO;

        salesOrder.setTotalCost(actualTotalCost);
        salesOrder.setUnitCost(actualUnitCost);
        salesOrder.setGrossProfit(actualGrossProfit);
        salesOrder.setProfitMarginPercentage(actualMarginPct);
        salesOrder.setStatus(SalesOrderStatus.DELIVERED);
        SalesOrder saved = salesOrderRepository.save(salesOrder);
        return mapToResponse(saved);
    }

    /**
     * Helper to map a SalesOrder entity to its response DTO.
     * For undelivered orders, recalculates live FIFO cost based on current warehouse lot costs.
     *
     * @param order The SalesOrder entity.
     * @return The response DTO.
     */
    private SalesOrderResponse mapToResponse(SalesOrder order) {
        BigDecimal unitCost = order.getUnitCost();
        BigDecimal totalCost = order.getTotalCost();
        BigDecimal grossProfit = order.getGrossProfit();
        BigDecimal profitMarginPercentage = order.getProfitMarginPercentage();

        if (order.getStatus() != SalesOrderStatus.DELIVERED) {
            ProfitCalculationResponse profitResult = profitCalculationService.computeProfit(
                    order.getProduct(), order.getOrderedQuantity(), order.getUnitPrice(), null, null, order.getCurrency()
            );
            unitCost = profitResult.getBlendedUnitCost();
            totalCost = profitResult.getTotalCogs();
            grossProfit = profitResult.getTotalGrossProfit();
            profitMarginPercentage = profitResult.getProfitMarginPercentage();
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
                .build();
    }

    /**
     * Resolves unit cost for a physical lot.
     */
    private BigDecimal getLotUnitCost(MaterialLot lot, Product product) {
        if (lot.getUnitCost() != null) {
            return lot.getUnitCost();
        }
        if (lot.getPurchaseOrder() != null && lot.getPurchaseOrder().getUnitPrice() != null) {
            return lot.getPurchaseOrder().getUnitPrice();
        }
        if (product.getRawMaterialCost() != null && product.getRawMaterialCost().compareTo(BigDecimal.ZERO) > 0) {
            return product.getRawMaterialCost();
        }
        if (product.getStandardCost() != null) {
            return product.getStandardCost();
        }
        return BigDecimal.ZERO;
    }

    private static class CostResult {
        final BigDecimal unitCost;
        final BigDecimal totalCost;

        CostResult(BigDecimal unitCost, BigDecimal totalCost) {
            this.unitCost = unitCost;
            this.totalCost = totalCost;
        }
    }

    /**
     * Calculates FIFO cost across available warehouse released lots, quarantine lots, standard fallback,
     * and factory production processing costs.
     */
    private CostResult calculateFifoCost(Product product, BigDecimal orderedQuantity) {
        if (orderedQuantity == null || orderedQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            return new CostResult(BigDecimal.ZERO, BigDecimal.ZERO);
        }

        BigDecimal remaining = orderedQuantity;
        BigDecimal materialCost = BigDecimal.ZERO;

        // 1. Check Released lots in FIFO sequence
        List<MaterialLot> releasedLots = materialLotRepository
                .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.RELEASED);

        for (MaterialLot lot : releasedLots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) break;
            BigDecimal available = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
            if (available.compareTo(BigDecimal.ZERO) <= 0) continue;

            BigDecimal consumed = available.min(remaining);
            BigDecimal lotCost = getLotUnitCost(lot, product);
            materialCost = materialCost.add(consumed.multiply(lotCost));
            remaining = remaining.subtract(consumed);
        }

        // 2. Check Quarantine lots in FIFO sequence (received PO shipments awaiting QC)
        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            List<MaterialLot> quarantineLots = materialLotRepository
                    .findByProductIdAndStatusOrderByCreatedAtAsc(product.getId(), LotStatus.QUARANTINE);

            for (MaterialLot lot : quarantineLots) {
                if (remaining.compareTo(BigDecimal.ZERO) <= 0) break;
                BigDecimal available = lot.getQuantity() != null ? lot.getQuantity() : BigDecimal.ZERO;
                if (available.compareTo(BigDecimal.ZERO) <= 0) continue;

                BigDecimal consumed = available.min(remaining);
                BigDecimal lotCost = getLotUnitCost(lot, product);
                materialCost = materialCost.add(consumed.multiply(lotCost));
                remaining = remaining.subtract(consumed);
            }
        }

        // 3. Fallback to product raw material cost for unallocated shortage
        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal rawMatFallback = (product.getRawMaterialCost() != null && product.getRawMaterialCost().compareTo(BigDecimal.ZERO) > 0)
                    ? product.getRawMaterialCost()
                    : (product.getStandardCost() != null ? product.getStandardCost() : BigDecimal.ZERO);
            materialCost = materialCost.add(remaining.multiply(rawMatFallback));
        }

        BigDecimal productionProcessingCost = orderedQuantity.multiply(
                product.getProductionCost() != null ? product.getProductionCost() : BigDecimal.ZERO
        );
        BigDecimal totalCost = materialCost.add(productionProcessingCost);
        BigDecimal unitCost = totalCost.divide(orderedQuantity, 4, java.math.RoundingMode.HALF_UP);
        return new CostResult(unitCost, totalCost);
    }
}
