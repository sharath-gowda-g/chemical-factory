package com.zs.sales.repository;

import com.zs.sales.model.SalesOrder;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for SalesOrder entities.
 */
@Repository
public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    /** All sales orders with customer, product fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"customer", "product"})
    List<SalesOrder> findAll(Sort sort);

    /**
     * Checks if a sales order number already exists.
     *
     * @param orderNumber The order number string.
     * @return true if exists, false otherwise.
     */
    boolean existsByOrderNumber(String orderNumber);

    /**
     * Finds a sales order by its order number.
     *
     * @param orderNumber The order number string.
     * @return Optional containing the SalesOrder if found.
     */
    Optional<SalesOrder> findByOrderNumber(String orderNumber);
}
