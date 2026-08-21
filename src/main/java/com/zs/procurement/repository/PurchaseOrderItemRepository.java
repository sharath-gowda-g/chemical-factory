package com.zs.procurement.repository;

import com.zs.procurement.model.PurchaseOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository for PurchaseOrderItem lines.
 */
@Repository
public interface PurchaseOrderItemRepository extends JpaRepository<PurchaseOrderItem, Long> {

    /**
     * Finds all line items for a purchase order.
     *
     * @param purchaseOrderId The purchase order database ID.
     * @return List of purchase order items.
     */
    List<PurchaseOrderItem> findByPurchaseOrderId(Long purchaseOrderId);
}
