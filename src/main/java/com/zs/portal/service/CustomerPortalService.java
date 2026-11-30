package com.zs.portal.service;

import com.zs.common.exception.ResourceNotFoundException;
import com.zs.billing.service.InvoiceService;
import com.zs.billing.dto.InvoiceResponse;
import java.util.Optional;
import com.zs.sales.service.SalesOrderService;
import com.zs.sales.model.SalesOrder;
import com.zs.portal.dto.CustomerOrderView;
import com.zs.common.exception.InvalidRequestException;
import com.zs.auth.service.AuthService;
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
    private final SalesOrderService salesOrderService;
    private final AuthService authService;
    private final InvoiceService invoiceService;

    /**
     * Places an order from the self-service portal for the signed-in customer.
     * <ul>
     *   <li>A login already linked to a customer always orders for that customer; the GSTIN entered
     *       must match (so nobody can order in another company's name).</li>
     *   <li>On a login's first order the customer is found by GSTIN, then email, or registered, and
     *       the login is linked to it.</li>
     * </ul>
     * The response is customer-safe: no factory cost or profit figures.
     *
     * @throws InvalidRequestException If the GSTIN does not match the account's company.
     */
    @Transactional
    public CustomerOrderView placePortalOrder(String accountEmail, CustomerOrderPortalRequest request) {
        Product product = productService.getProductEntity(request.getProductId());

        String normGst = request.getGstNumber().trim().toUpperCase();
        String normEmail = request.getEmail().trim().toLowerCase();
        String companyName = request.getCompanyName().trim();

        Optional<Long> linkedCustomerId = authService.getLinkedCustomerId(accountEmail);
        if (linkedCustomerId.isPresent()) {
            Customer linked = customerService.getCustomerEntity(linkedCustomerId.get());
            if (linked.getGstNumber() != null && !linked.getGstNumber().equalsIgnoreCase(normGst)) {
                throw new InvalidRequestException("The GSTIN entered does not match your company account ("
                        + linked.getCustomerCode() + ").");
            }
        }
        Customer customer = customerService.resolvePortalCustomer(
                companyName, normGst, normEmail, request.getPhone(), request.getDeliveryAddress());
        if (linkedCustomerId.isPresent() && !linkedCustomerId.get().equals(customer.getId())) {
            throw new InvalidRequestException("The company details entered do not match your company account.");
        }
        if (linkedCustomerId.isEmpty()) {
            authService.linkCustomer(accountEmail, customer.getId());
        }

        BigDecimal unitPrice = product.getBenchmarkSellingPrice() != null && product.getBenchmarkSellingPrice().compareTo(BigDecimal.ZERO) > 0
                ? product.getBenchmarkSellingPrice()
                : (product.getStandardCost() != null ? product.getStandardCost().multiply(BigDecimal.valueOf(1.3)) : BigDecimal.valueOf(35.00));

        SalesOrderRequest soRequest = SalesOrderRequest.builder()
                .customerId(customer.getId())
                .productId(product.getId())
                .orderedQuantity(request.getQuantity())
                .unitPrice(unitPrice)
                .notes(request.getNotes() != null ? request.getNotes() : "Customer Portal Web Order (" + normGst + ")")
                .build();

        SalesOrderResponse order = salesOrderPlacementService.placeCustomerOrder(soRequest);
        SalesOrder saved = salesOrderService.getSalesOrderEntity(order.getId());
        return CustomerOrderView.from(order, saved.getOrderDate(), saved.getExpectedDeliveryDate());
    }

    /** The signed-in customer's own orders, newest first (empty until the account is linked). */
    @Transactional(readOnly = true)
    public List<CustomerOrderView> getMyOrders(String accountEmail) {
        return authService.getLinkedCustomerId(accountEmail)
                .map(customerId -> salesOrderService.getOrdersForCustomer(customerId).stream()
                        .map(CustomerOrderView::from)
                        .toList())
                .orElse(List.of());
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

    /** The signed-in customer's GST invoices, newest first (empty until its first order). */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> getMyInvoices(String accountEmail) {
        return authService.getLinkedCustomerId(accountEmail)
                .map(invoiceService::getInvoicesForCustomer)
                .orElse(List.of());
    }

    /** One of the signed-in customer's invoices; another customer's invoice is reported as not found. */
    @Transactional(readOnly = true)
    public InvoiceResponse getMyInvoice(String accountEmail, Long invoiceId) {
        Long customerId = authService.getLinkedCustomerId(accountEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", "id", invoiceId));
        return invoiceService.getInvoiceForCustomer(invoiceId, customerId);
    }
}
