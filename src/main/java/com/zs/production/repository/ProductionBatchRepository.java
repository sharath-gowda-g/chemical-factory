package com.zs.production.repository;

import com.zs.common.enums.ProductionBatchStatus;
import com.zs.production.model.ProductionBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductionBatchRepository extends JpaRepository<ProductionBatch, Long> {

    @EntityGraph(attributePaths = {"product"})
    List<ProductionBatch> findAll(Sort sort);

    @EntityGraph(attributePaths = {"product"})
    List<ProductionBatch> findByStatus(ProductionBatchStatus status, Sort sort);

    /** Row-locks a batch so it cannot be started, completed or cancelled twice at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from ProductionBatch b where b.id = :id")
    Optional<ProductionBatch> findByIdForUpdate(@Param("id") Long id);

    /** Output still to come from batches of a product in the given statuses. */
    @Query("select coalesce(sum(b.plannedQuantity), 0) from ProductionBatch b "
            + "where b.product.id = :productId and b.status in :statuses")
    BigDecimal sumPlannedOutput(@Param("productId") Long productId, @Param("statuses") Collection<ProductionBatchStatus> statuses);

    /** Raw material that batches in the given statuses still need (not yet issued). */
    @Query("select coalesce(sum(c.requiredQuantity - c.issuedQuantity), 0) from ProductionBatchComponent c "
            + "where c.component.id = :productId and c.batch.status in :statuses")
    BigDecimal sumOutstandingComponentDemand(@Param("productId") Long productId,
                                             @Param("statuses") Collection<ProductionBatchStatus> statuses);

    @Query(value = "select nextval('production_batch_number_seq')", nativeQuery = true)
    long nextBatchNumberSequence();
}
