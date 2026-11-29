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
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for chemical MaterialLot entities.
 * Only the inventory module may use it; other modules go through the inventory services.
 */
@Repository
public interface MaterialLotRepository extends JpaRepository<MaterialLot, Long> {

    /** All lots with product and purchase order fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"product", "purchaseOrderLine", "purchaseOrderLine.purchaseOrder"})
    List<MaterialLot> findAll(Sort sort);

    /** Lots of one product in one status, oldest first (FIFO). */
    @Query("select l from MaterialLot l where l.product.id = :productId and l.status = :status "
            + "order by l.createdAt asc, l.id asc")
    List<MaterialLot> findFifo(@Param("productId") Long productId, @Param("status") LotStatus status);

    /**
     * Same as {@link #findFifo} but row-locks the lots until the transaction ends, so two concurrent
     * dispatches can never consume the same stock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from MaterialLot l where l.product.id = :productId and l.status = :status "
            + "order by l.createdAt asc, l.id asc")
    List<MaterialLot> findFifoForUpdate(@Param("productId") Long productId, @Param("status") LotStatus status);

    /** Lots of several products in the given statuses, oldest first, with purchase orders fetched. */
    @EntityGraph(attributePaths = {"purchaseOrderLine"})
    @Query("select l from MaterialLot l where l.product.id in :productIds and l.status in :statuses "
            + "order by l.createdAt asc, l.id asc")
    List<MaterialLot> findFifoByProductsAndStatuses(@Param("productIds") Collection<Long> productIds,
                                                   @Param("statuses") Collection<LotStatus> statuses);

    /** All lots of several products, oldest first, with purchase orders fetched. */
    @EntityGraph(attributePaths = {"purchaseOrderLine"})
    @Query("select l from MaterialLot l where l.product.id in :productIds order by l.createdAt asc, l.id asc")
    List<MaterialLot> findAllByProducts(@Param("productIds") Collection<Long> productIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from MaterialLot l where l.id = :id")
    Optional<MaterialLot> findByIdForUpdate(@Param("id") Long id);

    /** Stock totals per product and status, computed in the database (one query for any number of products). */
    @Query("select l.product.id as productId, l.status as status, coalesce(sum(l.quantity), 0) as quantity "
            + "from MaterialLot l where l.status in :statuses group by l.product.id, l.status")
    List<ProductStockRow> sumQuantityByProductAndStatus(@Param("statuses") Collection<LotStatus> statuses);

    @Query("select l.product.id as productId, l.status as status, coalesce(sum(l.quantity), 0) as quantity "
            + "from MaterialLot l where l.product.id = :productId and l.status in :statuses group by l.product.id, l.status")
    List<ProductStockRow> sumQuantityByStatusForProduct(@Param("productId") Long productId,
                                                       @Param("statuses") Collection<LotStatus> statuses);

    /** Projection row for aggregated stock queries. */
    interface ProductStockRow {
        Long getProductId();

        LotStatus getStatus();

        BigDecimal getQuantity();
    }
}
