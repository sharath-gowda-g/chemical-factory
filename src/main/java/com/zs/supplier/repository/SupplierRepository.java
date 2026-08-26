package com.zs.supplier.repository;

import com.zs.supplier.model.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA repository for Supplier and vendor entities.
 */
@Repository
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    /**
     * Checks if a supplier code is already registered.
     *
     * @param supplierCode Unique supplier code string.
     * @return true if exists, false otherwise.
     */
    boolean existsBySupplierCode(String supplierCode);

    /**
     * Finds a supplier by their unique code.
     *
     * @param supplierCode Unique supplier code string.
     * @return Optional containing the Supplier if found.
     */
    Optional<Supplier> findBySupplierCode(String supplierCode);
}
