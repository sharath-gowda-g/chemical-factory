package com.zs.customer.service;

import com.zs.common.tax.GstStates;
import com.zs.customer.dto.CustomerUpdateRequest;
import com.zs.audit.Audited;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business rules for customer account management.
 */
@Service
@RequiredArgsConstructor
public class CustomerService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final CustomerRepository customerRepository;

    /**
     * Creates and saves a new customer with validation and default terms.
     *
     * @param request The customer request payload.
     * @return Mapped CustomerResponse.
     * @throws DuplicateResourceException If customerCode already exists.
     */
    @Transactional
    @Audited(action = "CUSTOMER_CREATED", entityType = "Customer", details = "#result.customerCode + ' ' + #result.name")
    public CustomerResponse createCustomer(CustomerRequest request) {
        if (customerRepository.existsByCustomerCode(request.getCustomerCode())) {
            throw new DuplicateResourceException("Customer", "customerCode", request.getCustomerCode());
        }

        Customer customer = Customer.builder()
                .customerCode(request.getCustomerCode().trim().toUpperCase())
                .name(request.getName().trim())
                .gstNumber(request.getGstNumber() != null ? request.getGstNumber().trim().toUpperCase() : null)
                .stateCode(GstStates.require(request.getStateCode()))
                .email(request.getEmail())
                .phone(request.getPhone())
                .address(request.getAddress())
                .isActive(true)
                .build();

        Customer saved = customerRepository.save(customer);
        return mapToResponse(saved);
    }

    /**
     * Looks up a customer by database ID.
     *
     * @param id Customer ID.
     * @return CustomerResponse.
     * @throws ResourceNotFoundException If customer is not found.
     */
    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", "id", id));
        return mapToResponse(customer);
    }

    /**
     * Looks up a customer by unique code.
     *
     * @param customerCode Unique customer code string.
     * @return CustomerResponse.
     * @throws ResourceNotFoundException If customer is not found.
     */
    @Transactional(readOnly = true)
    public CustomerResponse getCustomerByCode(String customerCode) {
        Customer customer = customerRepository.findByCustomerCode(customerCode)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", "customerCode", customerCode));
        return mapToResponse(customer);
    }

    /**
     * Returns all customers.
     *
     * @return List of CustomerResponses.
     */
    @Transactional(readOnly = true)
    public List<CustomerResponse> getAllCustomers() {
        return customerRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Updates a customer's details and active flag; the customer code never changes.
     * Inactive customers cannot place new orders.
     */
    @Transactional
    @Audited(action = "CUSTOMER_UPDATED", entityType = "Customer",
            details = "#result.customerCode + (#request.active ? '' : ' (INACTIVE)')")
    public CustomerResponse updateCustomer(Long id, CustomerUpdateRequest request) {
        Customer customer = getCustomerEntity(id);
        customer.setName(request.getName().trim());
        customer.setGstNumber(request.getGstNumber() != null && !request.getGstNumber().isBlank()
                ? request.getGstNumber().trim().toUpperCase() : null);
        customer.setStateCode(GstStates.require(request.getStateCode()));
        customer.setEmail(request.getEmail());
        customer.setPhone(request.getPhone());
        customer.setAddress(request.getAddress());
        customer.setIsActive(request.getActive());
        return mapToResponse(customerRepository.save(customer));
    }

    // ------------------------------------------------------------------ module API for other modules

    /**
     * Loads a customer entity for use by other modules (e.g. to reference it from an order).
     *
     * @throws ResourceNotFoundException If customer is not found.
     */
    @Transactional(readOnly = true)
    public Customer getCustomerEntity(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", "id", id));
    }

    /**
     * Finds the customer placing a self-service portal order, or registers a new one.
     * Matching is by GSTIN first, then by email. Company name, GSTIN, address and phone are
     * refreshed from the latest order details.
     *
     * @param companyName     company name as entered (trimmed)
     * @param normalizedGst   GSTIN, trimmed and upper-cased
     * @param normalizedEmail email, trimmed and lower-cased
     * @param phone           optional phone
     * @param deliveryAddress optional delivery address
     * @return the matched or newly registered customer
     */
    @Transactional
    public Customer resolvePortalCustomer(String companyName, String normalizedGst, String normalizedEmail,
                                          String phone, String deliveryAddress) {
        Customer customer = customerRepository.findByGstNumber(normalizedGst)
                .or(() -> customerRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(normalizedEmail))
                .orElseGet(() -> {
                    String cleanCode = "CUST-" + (normalizedGst.length() >= 6 ? normalizedGst.substring(0, 6) : normalizedGst)
                            + "-" + (System.currentTimeMillis() % 10000);
                    Customer newCustomer = Customer.builder()
                            .customerCode(cleanCode)
                            .name(companyName)
                            .gstNumber(normalizedGst)
                            .email(normalizedEmail)
                            .phone(phone)
                            .address(deliveryAddress)
                            .isActive(true)
                            .build();
                    return customerRepository.save(newCustomer);
                });

        // Update company name / contact details if modified
        boolean hasAddress = deliveryAddress != null && !deliveryAddress.isBlank();
        if (!companyName.equalsIgnoreCase(customer.getName()) || hasAddress) {
            customer.setName(companyName);
            customer.setGstNumber(normalizedGst);
            if (hasAddress) {
                customer.setAddress(deliveryAddress.trim());
            }
            if (phone != null && !phone.isBlank()) {
                customer.setPhone(phone.trim());
            }
            customerRepository.save(customer);
        }
        return customer;
    }

    /**
     * Helper to map Customer entity to CustomerResponse DTO.
     *
     * @param c The Customer entity.
     * @return The response DTO.
     */
    private CustomerResponse mapToResponse(Customer c) {
        return CustomerResponse.builder()
                .id(c.getId())
                .customerCode(c.getCustomerCode())
                .name(c.getName())
                .gstNumber(c.getGstNumber())
                .stateCode(c.gstStateCode())
                .stateName(GstStates.nameOf(c.gstStateCode()))
                .email(c.getEmail())
                .phone(c.getPhone())
                .address(c.getAddress())
                .isActive(c.getIsActive())
                .build();
    }
}
