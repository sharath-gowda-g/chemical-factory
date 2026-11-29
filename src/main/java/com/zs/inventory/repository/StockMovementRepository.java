package com.zs.inventory.repository;

import com.zs.inventory.model.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Stock ledger. Only the inventory module may use it. */
@Repository
public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findByMaterialLotIdOrderByOccurredAtAscIdAsc(Long materialLotId);
}
