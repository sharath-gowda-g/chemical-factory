package com.zs.sales.repository;

import com.zs.sales.model.SalesOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository for SalesOrderItem line entities.
 */
@Repository
public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, Long> {

    /**
     * Finds all line items for a specific sales order.
     *
     * @param salesOrderId The sales order database ID.
     * @return List of sales order line items.
     */
    List<SalesOrderItem> findBySalesOrderId(Long salesOrderId);
}
