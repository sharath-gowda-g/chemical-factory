package com.zs.inventory.repository;

import com.zs.common.enums.LotStatus;
import com.zs.inventory.model.MaterialLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository for chemical MaterialLot entities.
 */
@Repository
public interface MaterialLotRepository extends JpaRepository<MaterialLot, Long> {
    List<MaterialLot> findByProductId(Long productId);
    List<MaterialLot> findByProductIdAndStatus(Long productId, LotStatus status);
    List<MaterialLot> findByProductIdAndStatusOrderByCreatedAtAsc(Long productId, LotStatus status);
}
