package com.zs.portal.service;

import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Service orchestrating customer self-service registration and chemical demand intake.
 */
@Service
@RequiredArgsConstructor
public class CustomerPortalService {

    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final SalesOrderService salesOrderService;

    /**
     * Places a customer order from the self-service B2B Customer Portal.
     * Automatically identifies or registers the customer account using their GSTIN, Company Name, and Email.
     *
     * @param request The portal order request payload.
     * @return Created and calculated SalesOrderResponse.
     */
    @Transactional
    public SalesOrderResponse placePortalOrder(CustomerOrderPortalRequest request) {
        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", request.getProductId()));

        String normGst = request.getGstNumber().trim().toUpperCase();
        String normEmail = request.getEmail().trim().toLowerCase();
        String companyName = request.getCompanyName().trim();

        // 1. Find or auto-register customer account
        Customer customer = customerRepository.findByGstNumber(normGst)
                .or(() -> customerRepository.findAll().stream()
                        .filter(c -> c.getEmail() != null && c.getEmail().equalsIgnoreCase(normEmail))
                        .findFirst())
                .orElseGet(() -> {
                    String cleanCode = "CUST-" + (normGst.length() >= 6 ? normGst.substring(0, 6) : normGst) + "-" + (System.currentTimeMillis() % 10000);
                    Customer newCustomer = Customer.builder()
                            .customerCode(cleanCode)
                            .name(companyName)
                            .gstNumber(normGst)
                            .email(normEmail)
                            .phone(request.getPhone())
                            .address(request.getDeliveryAddress())
                            .isActive(true)
                            .build();
                    return customerRepository.save(newCustomer);
                });

        // Update company name / contact details if modified
        if (!companyName.equalsIgnoreCase(customer.getName()) || (request.getDeliveryAddress() != null && !request.getDeliveryAddress().isBlank())) {
            customer.setName(companyName);
            customer.setGstNumber(normGst);
            if (request.getDeliveryAddress() != null && !request.getDeliveryAddress().isBlank()) {
                customer.setAddress(request.getDeliveryAddress().trim());
            }
            if (request.getPhone() != null && !request.getPhone().isBlank()) {
                customer.setPhone(request.getPhone().trim());
            }
            customerRepository.save(customer);
        }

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

        return salesOrderService.createSalesOrder(soRequest);
    }

    /**
     * Fetches all active products available for customer purchase with live catalog prices.
     *
     * @return List of chemical products.
     */
    @Transactional(readOnly = true)
    public List<Product> getAvailableCatalog() {
        return productRepository.findByIsActiveTrue();
    }
}
