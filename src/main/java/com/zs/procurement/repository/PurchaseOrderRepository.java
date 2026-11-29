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
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for PurchaseOrder procurement entities.
 */
@Repository
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    /** All purchase orders with supplier and lines fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"supplier", "lines", "lines.product"})
    List<PurchaseOrder> findAll(Sort sort);

    /** Purchase orders placed with one supplier, with lines fetched. */
    @EntityGraph(attributePaths = {"supplier", "lines", "lines.product"})
    List<PurchaseOrder> findBySupplierId(Long supplierId, Sort sort);

    /** Quantity of a chemical on purchase orders in the given statuses that has not been received yet. */
    @Query("select coalesce(sum(l.orderedQuantity - l.receivedQuantity), 0) from PurchaseOrderLine l "
            + "where l.product.id = :productId and l.purchaseOrder.status in :statuses")
    BigDecimal sumOutstandingQuantity(@Param("productId") Long productId,
                                      @Param("statuses") Collection<PurchaseOrderStatus> statuses);

    /** Suppliers with an order in the given status, for the given sales order, that includes the chemical. */
    @Query("select distinct l.purchaseOrder.supplier.id from PurchaseOrderLine l "
            + "where l.purchaseOrder.sourceSalesOrderId = :salesOrderId and l.product.id = :productId "
            + "and l.purchaseOrder.status = :status")
    List<Long> findSupplierIdsWithStatusForSalesOrderAndProduct(@Param("salesOrderId") Long salesOrderId,
                                                                @Param("productId") Long productId,
                                                                @Param("status") PurchaseOrderStatus status);

    /** Next value of the purchase order number sequence (see migration V6). */
    @Query(value = "select nextval('purchase_order_number_seq')", nativeQuery = true)
    long nextPoNumberSequence();

    /** A purchase order only if it belongs to the given supplier. */
    @EntityGraph(attributePaths = {"supplier", "lines", "lines.product"})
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
