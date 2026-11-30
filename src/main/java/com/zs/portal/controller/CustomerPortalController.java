package com.zs.portal.controller;

import org.springframework.web.bind.annotation.PathVariable;
import com.zs.billing.dto.InvoiceResponse;
import com.zs.common.response.ApiResponse;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.portal.service.CustomerPortalService;
import com.zs.product.dto.ProductResponse;
import com.zs.portal.dto.CustomerOrderView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller serving the customer self-service procurement portal.
 */
@RestController
@RequestMapping("/api/v1/customer-portal")
@RequiredArgsConstructor
@Tag(name = "Customer Self-Service Portal", description = "Endpoints for client registration, chemical demand intake, and order submissions")
public class CustomerPortalController {

    private final CustomerPortalService customerPortalService;

    /**
     * Submits a new chemical demand order from the B2B customer portal.
     *
     * @param request CustomerOrderPortalRequest containing Company Name, GSTIN, Email, Product, and Quantity.
     * @return Created SalesOrderResponse.
     */
    @PostMapping("/orders")
    @Operation(summary = "Submit a customer chemical order request")
    public ResponseEntity<ApiResponse<CustomerOrderView>> submitPortalOrder(
            Authentication authentication, @Valid @RequestBody CustomerOrderPortalRequest request) {
        CustomerOrderView response = customerPortalService.placePortalOrder(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Chemical order request placed successfully"));
    }

    /**
     * Retrieves active chemical catalog available for client procurement.
     *
     * @return List of chemical products.
     */
    @GetMapping("/catalog")
    @Operation(summary = "Get available chemical catalog for customer ordering")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getCustomerCatalog() {
        List<ProductResponse> catalog = customerPortalService.getAvailableCatalog();
        return ResponseEntity.ok(ApiResponse.ok(catalog));
    }

    @GetMapping("/orders")
    @Operation(summary = "The signed-in customer's own orders, newest first")
    public ResponseEntity<ApiResponse<List<CustomerOrderView>>> getMyOrders(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(customerPortalService.getMyOrders(authentication.getName())));
    }

    @GetMapping("/invoices")
    @Operation(summary = "The signed-in customer's GST invoices, newest first")
    public ResponseEntity<ApiResponse<List<InvoiceResponse>>> getMyInvoices(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(customerPortalService.getMyInvoices(authentication.getName())));
    }

    @GetMapping("/invoices/{id}")
    @Operation(summary = "One of the signed-in customer's invoices")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getMyInvoice(Authentication authentication, @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(customerPortalService.getMyInvoice(authentication.getName(), id)));
    }
}
