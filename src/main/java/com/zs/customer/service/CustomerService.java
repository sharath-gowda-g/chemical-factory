package com.zs.customer.service;

import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business rules for customer account management.
 */
@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;

    /**
     * Creates and saves a new customer with validation and default terms.
     *
     * @param request The customer request payload.
     * @return Mapped CustomerResponse.
     * @throws DuplicateResourceException If customerCode already exists.
     */
    @Transactional
    public CustomerResponse createCustomer(CustomerRequest request) {
        if (customerRepository.existsByCustomerCode(request.getCustomerCode())) {
            throw new DuplicateResourceException("Customer", "customerCode", request.getCustomerCode());
        }

        Customer customer = Customer.builder()
                .customerCode(request.getCustomerCode().trim().toUpperCase())
                .name(request.getName().trim())
                .email(request.getEmail())
                .phone(request.getPhone())
                .address(request.getAddress())
                .creditLimit(request.getCreditLimit() != null ? request.getCreditLimit() : BigDecimal.ZERO)
                .paymentTermsDays(request.getPaymentTermsDays() != null ? request.getPaymentTermsDays() : 30)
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
        return customerRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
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
                .email(c.getEmail())
                .phone(c.getPhone())
                .address(c.getAddress())
                .creditLimit(c.getCreditLimit())
                .paymentTermsDays(c.getPaymentTermsDays())
                .isActive(c.getIsActive())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }
}
