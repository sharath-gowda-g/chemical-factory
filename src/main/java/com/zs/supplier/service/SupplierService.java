package com.zs.supplier.service;

import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.repository.SupplierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for chemical supplier management.
 */
@Service
@RequiredArgsConstructor
public class SupplierService {

    private final SupplierRepository supplierRepository;

    /**
     * Creates and saves a new supplier record with rating and approval defaults.
     *
     * @param request Supplier request payload.
     * @return Mapped SupplierResponse.
     * @throws DuplicateResourceException If supplierCode already exists.
     */
    @Transactional
    public SupplierResponse createSupplier(SupplierRequest request) {
        if (supplierRepository.existsBySupplierCode(request.getSupplierCode())) {
            throw new DuplicateResourceException("Supplier", "supplierCode", request.getSupplierCode());
        }

        Supplier supplier = Supplier.builder()
                .supplierCode(request.getSupplierCode().trim().toUpperCase())
                .name(request.getName().trim())
                .email(request.getEmail())
                .phone(request.getPhone())
                .address(request.getAddress())
                .ratingScore(request.getRatingScore() != null ? request.getRatingScore() : new BigDecimal("5.00"))
                .paymentTermsDays(request.getPaymentTermsDays() != null ? request.getPaymentTermsDays() : 30)
                .isApproved(request.getIsApproved() != null ? request.getIsApproved() : true)
                .isActive(true)
                .build();

        Supplier saved = supplierRepository.save(supplier);
        return mapToResponse(saved);
    }

    /**
     * Finds a supplier by database ID.
     *
     * @param id Supplier database ID.
     * @return SupplierResponse.
     * @throws ResourceNotFoundException If supplier does not exist.
     */
    @Transactional(readOnly = true)
    public SupplierResponse getSupplierById(Long id) {
        Supplier supplier = supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", id));
        return mapToResponse(supplier);
    }

    /**
     * Finds a supplier by unique code.
     *
     * @param supplierCode Supplier code string.
     * @return SupplierResponse.
     * @throws ResourceNotFoundException If supplier does not exist.
     */
    @Transactional(readOnly = true)
    public SupplierResponse getSupplierByCode(String supplierCode) {
        Supplier supplier = supplierRepository.findBySupplierCode(supplierCode)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "supplierCode", supplierCode));
        return mapToResponse(supplier);
    }

    /**
     * Returns all registered suppliers.
     *
     * @return List of all SupplierResponses.
     */
    @Transactional(readOnly = true)
    public List<SupplierResponse> getAllSuppliers() {
        return supplierRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Maps Supplier entity to response DTO.
     *
     * @param s Supplier entity.
     * @return Mapped SupplierResponse.
     */
    private SupplierResponse mapToResponse(Supplier s) {
        return SupplierResponse.builder()
                .id(s.getId())
                .supplierCode(s.getSupplierCode())
                .name(s.getName())
                .email(s.getEmail())
                .phone(s.getPhone())
                .address(s.getAddress())
                .ratingScore(s.getRatingScore())
                .paymentTermsDays(s.getPaymentTermsDays())
                .isApproved(s.getIsApproved())
                .isActive(s.getIsActive())
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .build();
    }
}
