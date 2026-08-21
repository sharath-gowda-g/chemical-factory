package com.zs.quality.repository;

import com.zs.quality.model.QualityInspection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for QualityInspection entities.
 */
@Repository
public interface QualityInspectionRepository extends JpaRepository<QualityInspection, Long> {

    /**
     * Finds a quality inspection record by its unique inspection number.
     *
     * @param inspectionNumber Unique inspection number string.
     * @return Optional containing QualityInspection if found.
     */
    Optional<QualityInspection> findByInspectionNumber(String inspectionNumber);

    /**
     * Checks if an inspection number already exists.
     *
     * @param inspectionNumber Unique inspection number.
     * @return true if exists, false otherwise.
     */
    boolean existsByInspectionNumber(String inspectionNumber);

    /**
     * Finds all QC inspections performed on a specific material lot.
     *
     * @param materialLotId The material lot database ID.
     * @return List of matching QualityInspections.
     */
    List<QualityInspection> findByMaterialLotId(Long materialLotId);
}
