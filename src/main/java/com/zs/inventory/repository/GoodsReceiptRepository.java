package com.zs.inventory.repository;

import com.zs.inventory.model.GoodsReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA repository for GoodsReceipt (GRN) entities.
 */
@Repository
public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long> {

    /**
     * Finds a goods receipt by its GRN number.
     *
     * @param grnNumber GRN number string.
     * @return Optional containing GoodsReceipt if found.
     */
    Optional<GoodsReceipt> findByGrnNumber(String grnNumber);

    /**
     * Checks if a GRN number already exists.
     *
     * @param grnNumber GRN number string.
     * @return true if exists, false otherwise.
     */
    boolean existsByGrnNumber(String grnNumber);
}
