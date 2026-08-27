package com.zs.sales.service;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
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

        BigDecimal totalAmount = request.getOrderedQuantity().multiply(request.getUnitPrice());

        SalesOrder salesOrder = SalesOrder.builder()
                .orderNumber(orderNumber)
                .customer(customer)
                .product(product)
                .orderedQuantity(request.getOrderedQuantity())
                .unit(request.getUnit() != null ? request.getUnit() : product.getUnitOfMeasure())
                .unitPrice(request.getUnitPrice())
                .totalAmount(totalAmount)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(SalesOrderStatus.CONFIRMED)
                .currency(request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "USD")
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
     * Helper to map a SalesOrder entity to its response DTO.
     *
     * @param order The SalesOrder entity.
     * @return The response DTO.
     */
    private SalesOrderResponse mapToResponse(SalesOrder order) {
        return SalesOrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerCode(order.getCustomer().getCustomerCode())
                .productCode(order.getProduct().getCode())
                .orderedQuantity(order.getOrderedQuantity())
                .unit(order.getUnit())
                .unitPrice(order.getUnitPrice())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .createdAt(order.getCreatedAt())
                .build();
    }
}
