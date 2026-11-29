package com.zs.inventory.repository;

import com.zs.common.enums.LotStatus;
import com.zs.inventory.model.MaterialLot;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for chemical MaterialLot entities.
 * Only the inventory module may use it; other modules go through the inventory services.
 */
@Repository
public interface MaterialLotRepository extends JpaRepository<MaterialLot, Long> {

    /** Number of lots already received against a purchase order line (one per delivery). */
    long countByPurchaseOrderLineId(Long purchaseOrderLineId);

    /** All lots with product and purchase order fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"product", "purchaseOrderLine", "purchaseOrderLine.purchaseOrder"})
    List<MaterialLot> findAll(Sort sort);

    /**
     * Usable (not expired) lots of one product in one status, in dispatch order: earliest expiry first
     * (FEFO), lots without an expiry date last, then oldest first (FIFO).
     */
    @Query("select l from MaterialLot l where l.product.id = :productId and l.status = :status "
            + "and (l.expiryDate is null or l.expiryDate >= :today) "
            + "order by l.expiryDate asc nulls last, l.createdAt asc, l.id asc")
    List<MaterialLot> findFifo(@Param("productId") Long productId, @Param("status") LotStatus status,
                               @Param("today") LocalDate today);

    /**
     * Same as {@link #findFifo} but row-locks the lots until the transaction ends, so two concurrent
     * dispatches can never consume the same stock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from MaterialLot l where l.product.id = :productId and l.status = :status "
            + "and (l.expiryDate is null or l.expiryDate >= :today) "
            + "order by l.expiryDate asc nulls last, l.createdAt asc, l.id asc")
    List<MaterialLot> findFifoForUpdate(@Param("productId") Long productId, @Param("status") LotStatus status,
                                        @Param("today") LocalDate today);

    /** Usable lots of several products in the given statuses, in dispatch order (FEFO, then FIFO). */
    @EntityGraph(attributePaths = {"purchaseOrderLine"})
    @Query("select l from MaterialLot l where l.product.id in :productIds and l.status in :statuses "
            + "and (l.expiryDate is null or l.expiryDate >= :today) "
            + "order by l.expiryDate asc nulls last, l.createdAt asc, l.id asc")
    List<MaterialLot> findFifoByProductsAndStatuses(@Param("productIds") Collection<Long> productIds,
                                                   @Param("statuses") Collection<LotStatus> statuses,
                                                   @Param("today") LocalDate today);

    /** All lots of several products, oldest first, with purchase orders fetched. */
    @EntityGraph(attributePaths = {"purchaseOrderLine"})
    @Query("select l from MaterialLot l where l.product.id in :productIds order by l.createdAt asc, l.id asc")
    List<MaterialLot> findAllByProducts(@Param("productIds") Collection<Long> productIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from MaterialLot l where l.id = :id")
    Optional<MaterialLot> findByIdForUpdate(@Param("id") Long id);

    /** Stock totals per product and status, computed in the database (one query for any number of products). */
    @Query("select l.product.id as productId, l.status as status, coalesce(sum(l.quantity), 0) as quantity "
            + "from MaterialLot l where l.status in :statuses and (l.expiryDate is null or l.expiryDate >= :today) group by l.product.id, l.status")
    List<ProductStockRow> sumQuantityByProductAndStatus(@Param("statuses") Collection<LotStatus> statuses,
                                                       @Param("today") LocalDate today);

    @Query("select l.product.id as productId, l.status as status, coalesce(sum(l.quantity), 0) as quantity "
            + "from MaterialLot l where l.product.id = :productId and l.status in :statuses and (l.expiryDate is null or l.expiryDate >= :today) "
            + "group by l.product.id, l.status")
    List<ProductStockRow> sumQuantityByStatusForProduct(@Param("productId") Long productId,
                                                       @Param("statuses") Collection<LotStatus> statuses,
                                                       @Param("today") LocalDate today);

    /** Ids of lots in the given statuses whose expiry date is before {@code today}. */
    @Query("select l.id from MaterialLot l where l.status in :statuses and l.expiryDate < :today order by l.id")
    List<Long> findExpiredLotIds(@Param("statuses") Collection<LotStatus> statuses, @Param("today") LocalDate today);

    /** Lots in the given statuses expiring between two dates (inclusive), soonest first. */
    @EntityGraph(attributePaths = {"product", "purchaseOrderLine", "purchaseOrderLine.purchaseOrder"})
    @Query("select l from MaterialLot l where l.status in :statuses and l.expiryDate between :from and :to "
            + "order by l.expiryDate asc, l.id asc")
    List<MaterialLot> findExpiringBetween(@Param("statuses") Collection<LotStatus> statuses,
                                          @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Projection row for aggregated stock queries. */
    interface ProductStockRow {
        Long getProductId();

        LotStatus getStatus();

        BigDecimal getQuantity();
    }
}
