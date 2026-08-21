package com.zs.procurement.repository;

import com.zs.procurement.model.MaterialRequirement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MaterialRequirementRepository extends JpaRepository<MaterialRequirement, Long> {
    List<MaterialRequirement> findBySalesOrderId(Long salesOrderId);
    Optional<MaterialRequirement> findByRequirementNumber(String requirementNumber);
    Optional<MaterialRequirement> findBySalesOrderIdAndProductId(Long salesOrderId, Long productId);
}
