package com.zs.procurement.repository;

import com.zs.procurement.model.PurchaseOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for PurchaseOrder procurement entities.
 */
@Repository
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    /**
     * Checks if a PO number is already in use.
     *
     * @param poNumber PO number string.
     * @return true if exists, false otherwise.
     */
    boolean existsByPoNumber(String poNumber);

    /**
     * Finds a purchase order by PO number.
     *
     * @param poNumber PO number string.
     * @return Optional containing PurchaseOrder if found.
     */
    Optional<PurchaseOrder> findByPoNumber(String poNumber);

    /**
     * Finds all purchase orders issued to a specific supplier.
     *
     * @param supplierId The supplier database ID.
     * @return List of matching purchase orders.
     */
    List<PurchaseOrder> findBySupplierId(Long supplierId);
}
