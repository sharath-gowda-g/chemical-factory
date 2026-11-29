package com.zs.portal.service;

import com.zs.customer.model.Customer;
import com.zs.customer.service.CustomerService;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.product.model.Product;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.fulfillment.service.SalesOrderPlacementService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Service orchestrating customer self-service registration and chemical demand intake.
 */
@Service
@RequiredArgsConstructor
public class CustomerPortalService {

    private final CustomerService customerService;
    private final ProductService productService;
    private final SalesOrderPlacementService salesOrderPlacementService;

    /**
     * Places a customer order from the self-service B2B Customer Portal.
     * Automatically identifies or registers the customer account using their GSTIN, Company Name, and Email.
     *
     * @param request The portal order request payload.
     * @return Created and calculated SalesOrderResponse.
     */
    @Transactional
    public SalesOrderResponse placePortalOrder(CustomerOrderPortalRequest request) {
        Product product = productService.getProductEntity(request.getProductId());

        String normGst = request.getGstNumber().trim().toUpperCase();
        String normEmail = request.getEmail().trim().toLowerCase();
        String companyName = request.getCompanyName().trim();

        // 1. Find or auto-register customer account
        Customer customer = customerService.resolvePortalCustomer(
                companyName, normGst, normEmail, request.getPhone(), request.getDeliveryAddress());

        // 2. Resolve selling price from chemical benchmark price
        BigDecimal unitPrice = product.getBenchmarkSellingPrice() != null && product.getBenchmarkSellingPrice().compareTo(BigDecimal.ZERO) > 0
                ? product.getBenchmarkSellingPrice()
                : (product.getStandardCost() != null ? product.getStandardCost().multiply(BigDecimal.valueOf(1.3)) : BigDecimal.valueOf(35.00));

        String orderNumber = "SO-" + System.currentTimeMillis();

        SalesOrderRequest soRequest = SalesOrderRequest.builder()
                .orderNumber(orderNumber)
                .customerId(customer.getId())
                .productId(product.getId())
                .orderedQuantity(request.getQuantity())
                .unitPrice(unitPrice)
                .notes(request.getNotes() != null ? request.getNotes() : "Customer Portal Web Order (" + normGst + ")")
                .build();

        return salesOrderPlacementService.placeCustomerOrder(soRequest);
    }

    /**
     * Fetches all active products available for customer purchase with live catalog prices.
     *
     * @return List of chemical products (DTOs, never JPA entities).
     */
    @Transactional(readOnly = true)
    public List<ProductResponse> getAvailableCatalog() {
        return productService.getActiveCatalog();
    }
}
