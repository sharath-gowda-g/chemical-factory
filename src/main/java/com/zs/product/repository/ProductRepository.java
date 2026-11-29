package com.zs.product.repository;

import com.zs.product.model.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA repository for chemical Product entities.
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    /**
     * Checks if a product with the given SKU code exists.
     *
     * @param code The SKU code string.
     * @return true if exists, false otherwise.
     */
    boolean existsByCode(String code);

    /**
     * Finds a product by its unique SKU code.
     *
     * @param code The SKU code string.
     * @return Optional containing the Product if found.
     */
    Optional<Product> findByCode(String code);

    java.util.List<Product> findByIsActiveTrueOrderByIdAsc();
}
