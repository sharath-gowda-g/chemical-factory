package com.zs.sales.service;

import com.zs.common.enums.OrderItemStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderItemRequest;
import com.zs.sales.dto.SalesOrderItemResponse;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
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
     * Creates and calculates a new Sales Order with associated line items within a transaction.
     *
     * @param request The sales order request payload.
     * @return Created SalesOrderResponse.
     * @throws DuplicateResourceException If orderNumber is already registered.
     * @throws ResourceNotFoundException  If customerId or any productId is invalid.
     */
    @Transactional
    public SalesOrderResponse createSalesOrder(SalesOrderRequest request) {
        if (salesOrderRepository.existsByOrderNumber(request.getOrderNumber())) {
            throw new DuplicateResourceException("SalesOrder", "orderNumber", request.getOrderNumber());
        }

        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", "id", request.getCustomerId()));

        LocalDate orderDate = request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now();
        LocalDate expectedDeliveryDate = request.getExpectedDeliveryDate() != null ? request.getExpectedDeliveryDate() : orderDate.plusDays(7);

        SalesOrder salesOrder = SalesOrder.builder()
                .orderNumber(request.getOrderNumber().trim().toUpperCase())
                .customer(customer)
                .orderDate(orderDate)
                .expectedDeliveryDate(expectedDeliveryDate)
                .status(SalesOrderStatus.CONFIRMED)
                .currency(request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "USD")
                .shippingAddress(request.getShippingAddress() != null ? request.getShippingAddress() : customer.getAddress())
                .paymentTerms(request.getPaymentTerms() != null ? request.getPaymentTerms() : (customer.getPaymentTermsDays() != null ? customer.getPaymentTermsDays() + " Days" : "Net 30"))
                .specialInstructions(request.getSpecialInstructions())
                .items(new ArrayList<>())
                .build();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (SalesOrderItemRequest itemReq : request.getItems()) {
            Product product = productRepository.findById(itemReq.getProductId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product", "id", itemReq.getProductId()));

            BigDecimal itemTotal = itemReq.getOrderedQuantity().multiply(itemReq.getUnitPrice());
            totalAmount = totalAmount.add(itemTotal);

            SalesOrderItem item = SalesOrderItem.builder()
                    .salesOrder(salesOrder)
                    .product(product)
                    .orderedQuantity(itemReq.getOrderedQuantity())
                    .allocatedQuantity(BigDecimal.ZERO)
                    .dispatchedQuantity(BigDecimal.ZERO)
                    .unit(itemReq.getUnit() != null ? itemReq.getUnit() : product.getUnitOfMeasure())
                    .unitPrice(itemReq.getUnitPrice())
                    .totalPrice(itemTotal)
                    .status(OrderItemStatus.PENDING)
                    .notes(itemReq.getNotes())
                    .build();

            salesOrder.getItems().add(item);
        }

        salesOrder.setTotalAmount(totalAmount);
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
        List<SalesOrderItemResponse> itemResponses = order.getItems().stream()
                .map(item -> SalesOrderItemResponse.builder()
                        .id(item.getId())
                        .productId(item.getProduct().getId())
                        .productCode(item.getProduct().getCode())
                        .productName(item.getProduct().getName())
                        .orderedQuantity(item.getOrderedQuantity())
                        .allocatedQuantity(item.getAllocatedQuantity())
                        .dispatchedQuantity(item.getDispatchedQuantity())
                        .unit(item.getUnit())
                        .unitPrice(item.getUnitPrice())
                        .totalPrice(item.getTotalPrice())
                        .status(item.getStatus())
                        .notes(item.getNotes())
                        .build())
                .collect(Collectors.toList());

        return SalesOrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerId(order.getCustomer().getId())
                .customerCode(order.getCustomer().getCustomerCode())
                .customerName(order.getCustomer().getName())
                .orderDate(order.getOrderDate())
                .expectedDeliveryDate(order.getExpectedDeliveryDate())
                .status(order.getStatus())
                .totalAmount(order.getTotalAmount())
                .currency(order.getCurrency())
                .shippingAddress(order.getShippingAddress())
                .paymentTerms(order.getPaymentTerms())
                .specialInstructions(order.getSpecialInstructions())
                .items(itemResponses)
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }
}
