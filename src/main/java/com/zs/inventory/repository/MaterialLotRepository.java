package com.zs.inventory.repository;

import com.zs.inventory.model.MaterialLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for chemical MaterialLot entities.
 */
@Repository
public interface MaterialLotRepository extends JpaRepository<MaterialLot, Long> {
}
