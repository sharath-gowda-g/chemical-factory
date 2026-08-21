package com.zs.inventory.repository;

import com.zs.common.enums.LotStatus;
import com.zs.inventory.model.MaterialLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for chemical MaterialLot entities.
 */
@Repository
public interface MaterialLotRepository extends JpaRepository<MaterialLot, Long> {

    /**
     * Finds a material lot by its unique internal lot number.
     *
     * @param lotNumber Unique lot number string (e.g. LOT-CHEM-01-GRN-01).
     * @return Optional containing MaterialLot if found.
     */
    Optional<MaterialLot> findByLotNumber(String lotNumber);

    /**
     * Checks if a lot number already exists.
     *
     * @param lotNumber Unique lot number string.
     * @return true if exists, false otherwise.
     */
    boolean existsByLotNumber(String lotNumber);

    /**
     * Finds all lots of a given product with a specific lot status (e.g. RELEASED or QUARANTINE).
     *
     * @param productId Product database ID.
     * @param status    LotStatus filter.
     * @return List of matching MaterialLots.
     */
    List<MaterialLot> findByProductIdAndStatus(Long productId, LotStatus status);

    /**
     * Finds all lots for a given product ID regardless of status.
     *
     * @param productId Product database ID.
     * @return List of MaterialLots.
     */
    List<MaterialLot> findByProductId(Long productId);
}
