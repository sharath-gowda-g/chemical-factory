package com.zs.procurement.repository;

import com.zs.procurement.model.MaterialRequirement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for MaterialRequirement (MRP shortage) entities.
 */
@Repository
public interface MaterialRequirementRepository extends JpaRepository<MaterialRequirement, Long> {

    /**
     * Finds all material requirements calculated for a specific sales order.
     *
     * @param salesOrderId The sales order database ID.
     * @return List of material requirements.
     */
    List<MaterialRequirement> findBySalesOrderId(Long salesOrderId);

    /**
     * Finds a requirement by its unique requirement number string.
     *
     * @param requirementNumber Unique requirement number.
     * @return Optional containing MaterialRequirement if found.
     */
    Optional<MaterialRequirement> findByRequirementNumber(String requirementNumber);

    /**
     * Finds a requirement by sales order ID and product ID combination.
     *
     * @param salesOrderId Sales order database ID.
     * @param productId    Product database ID.
     * @return Optional containing MaterialRequirement if found.
     */
    Optional<MaterialRequirement> findBySalesOrderIdAndProductId(Long salesOrderId, Long productId);
}
