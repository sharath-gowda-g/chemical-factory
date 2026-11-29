package com.zs.quality.repository;

import com.zs.quality.model.QualityInspection;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository for QualityInspection entities.
 */
@Repository
public interface QualityInspectionRepository extends JpaRepository<QualityInspection, Long> {

    /** All inspections with materialLot fetched in the same query (avoids N+1 on listing), in the given order. */
    @Override
    @EntityGraph(attributePaths = {"materialLot"})
    List<QualityInspection> findAll(Sort sort);

    /**
     * Checks if an inspection number already exists.
     *
     * @param inspectionNumber Unique inspection number.
     * @return true if exists, false otherwise.
     */
    boolean existsByInspectionNumber(String inspectionNumber);
}
