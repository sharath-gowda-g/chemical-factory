package com.zs.inventory.repository;

import com.zs.inventory.model.LotAllocationEntry;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/** Lot-to-order-line allocations. Only the inventory module may use it. */
@Repository
public interface LotAllocationRepository extends JpaRepository<LotAllocationEntry, Long> {

    @EntityGraph(attributePaths = {"materialLot"})
    List<LotAllocationEntry> findBySalesOrderLineIdInOrderByIdAsc(Collection<Long> salesOrderLineIds);

    List<LotAllocationEntry> findByMaterialLotIdOrderByIdAsc(Long materialLotId);
}
