package com.zs.customer.controller;

import com.zs.customer.dto.CustomerUpdateRequest;
import org.springframework.web.bind.annotation.PutMapping;
import com.zs.common.response.ApiResponse;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for managing client and customer account records.
 */
@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
@Tag(name = "Customer Management", description = "Operations for onboarding and managing customer accounts")
public class CustomerController {

    private final CustomerService customerService;

    /**
     * Creates a new customer record.
     *
     * @param request Customer payload with contact details and terms.
     * @return ApiResponse containing the created CustomerResponse.
     */
    @PostMapping
    @Operation(summary = "Create a new customer")
    // ResponseEntity = complete HTTP response
    // ApiResponse = standard API response wrapper
    // CustomerResponse = actual customer data
    // So: HTTP response → API wrapper → customer data
    public ResponseEntity<ApiResponse<CustomerResponse>> createCustomer(@Valid @RequestBody CustomerRequest request) {
        CustomerResponse response = customerService.createCustomer(request);
        return new ResponseEntity<>(ApiResponse.created(response, "Customer created successfully"), HttpStatus.CREATED);
    }

    /**
     * Retrieves a customer by ID.
     *
     * @param id The customer ID.
     * @return ApiResponse containing the CustomerResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get customer by ID")
    public ResponseEntity<ApiResponse<CustomerResponse>> getCustomerById(@PathVariable Long id) {
        CustomerResponse response = customerService.getCustomerById(id);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Retrieves a customer by their unique code.
     *
     * @param customerCode The unique customer code (e.g. CUST-APEX).
     * @return ApiResponse containing the CustomerResponse.
     */
    @GetMapping("/code/{customerCode}")
    @Operation(summary = "Get customer by customer code")
    public ResponseEntity<ApiResponse<CustomerResponse>> getCustomerByCode(@PathVariable String customerCode) {
        CustomerResponse response = customerService.getCustomerByCode(customerCode);
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /**
     * Lists all registered customers.
     *
     * @return ApiResponse containing the list of CustomerResponse.
     */
    @GetMapping
    @Operation(summary = "List all customers")
    public ResponseEntity<ApiResponse<List<CustomerResponse>>> getAllCustomers() {
        List<CustomerResponse> response = customerService.getAllCustomers();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a customer (code cannot change); set active=false to block new orders")
    public ResponseEntity<ApiResponse<CustomerResponse>> updateCustomer(@PathVariable Long id,
                                                                        @Valid @RequestBody CustomerUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.updateCustomer(id, request), "Customer updated"));
    }
}
