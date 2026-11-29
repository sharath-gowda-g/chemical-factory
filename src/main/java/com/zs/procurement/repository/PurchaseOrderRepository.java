package com.zs.procurement.repository;

import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.procurement.model.PurchaseOrder;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for PurchaseOrder procurement entities.
 */
@Repository
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    /** All purchase orders with supplier and product fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"supplier", "product"})
    List<PurchaseOrder> findAll(Sort sort);

    /** Purchase orders placed with one supplier, with product fetched. */
    @EntityGraph(attributePaths = {"supplier", "product"})
    List<PurchaseOrder> findBySupplierId(Long supplierId, Sort sort);

    /** Total quantity on purchase orders of a chemical in the given status. */
    @Query("select coalesce(sum(p.orderedQuantity), 0) from PurchaseOrder p where p.product.id = :productId and p.status = :status")
    BigDecimal sumOrderedQuantity(@Param("productId") Long productId, @Param("status") PurchaseOrderStatus status);

    /** A purchase order only if it belongs to the given supplier. */
    @EntityGraph(attributePaths = {"supplier", "product"})
    Optional<PurchaseOrder> findByIdAndSupplierId(Long id, Long supplierId);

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
}
