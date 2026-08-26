package com.zs.quality.repository;

import com.zs.quality.model.QualityInspection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for QualityInspection entities.
 */
@Repository
public interface QualityInspectionRepository extends JpaRepository<QualityInspection, Long> {

    /**
     * Checks if an inspection number already exists.
     *
     * @param inspectionNumber Unique inspection number.
     * @return true if exists, false otherwise.
     */
    boolean existsByInspectionNumber(String inspectionNumber);
}
