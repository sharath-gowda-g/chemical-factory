package com.zs.quality.service;

import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.audit.Audited;
import com.zs.common.enums.InspectionStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.service.InventoryStockService;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.model.QualityInspection;
import com.zs.quality.repository.QualityInspectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing quality control inspection logic, lot release decisions, and stock replenishment.
 */
@Service
@RequiredArgsConstructor
public class QualityInspectionService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final QualityInspectionRepository qualityInspectionRepository;
    private final InventoryStockService inventoryStockService;

    /**
     * Records a chemical test inspection. If PASSED:
     * 1. Updates MaterialLot status to RELEASED.
     * 2. Moves lot location to Main Chemical Warehouse.
     * 3. Generates Certificate of Analysis (COA) number.
         * If FAILED: marks lot REJECTED and moves to hazardous quarantine isolation.
     *
     * @param request Quality inspection request payload.
     * @return QualityInspectionResponse.
     * @throws DuplicateResourceException If inspectionNumber already exists.
     * @throws ResourceNotFoundException  If materialLotId is invalid.
     */
    @Transactional
    @Audited(action = "QC_INSPECTION_RECORDED", entityType = "QualityInspection",
            details = "#result.lotNumber + ' ' + #result.status + ' (purity ' + #result.purityPercentage + ', pH ' + #result.phValue + ')'")
    public QualityInspectionResponse createInspection(QualityInspectionRequest request) {
        MaterialLot lot = inventoryStockService.getLotForUpdate(request.getMaterialLotId());

        String inspectionNumber = (request.getInspectionNumber() != null && !request.getInspectionNumber().isBlank())
                ? request.getInspectionNumber().trim().toUpperCase()
                : "QC-" + lot.getLotNumber().replace("LOT-", "");

        if (qualityInspectionRepository.existsByInspectionNumber(inspectionNumber)) {
            throw new DuplicateResourceException("QualityInspection", "inspectionNumber", inspectionNumber);
        }

        InspectionStatus inspectionStatus = request.getStatus() != null ? request.getStatus() : InspectionStatus.PASSED;

        String coaNumber = null;
        if (inspectionStatus == InspectionStatus.PASSED) {
            if (lot.isExpiredOn(LocalDate.now())) {
                throw new BusinessRuleViolationException("Lot " + lot.getLotNumber() + " expired on " + lot.getExpiryDate()
                        + " and cannot be released.");
            }
            coaNumber = "COA-" + inspectionNumber;
            inventoryStockService.releaseAfterQc(lot, inspectionNumber);
        } else {
            inventoryStockService.rejectAfterQc(lot, inspectionNumber);
        }

        QualityInspection inspection = QualityInspection.builder()
                .inspectionNumber(inspectionNumber)
                .materialLot(lot)
                .inspectionDate(LocalDate.now())
                .inspector(request.getInspector() != null ? request.getInspector() : "QC_LAB_ANALYST")
                .status(inspectionStatus)
                .purityPercentage(request.getPurityPercentage())
                .phValue(request.getPhValue())
                .certificateOfAnalysisNumber(coaNumber)
                .remarks(request.getRemarks())
                .build();

        QualityInspection saved = qualityInspectionRepository.save(inspection);
        return mapToResponse(saved);
    }

    /**
     * Looks up an inspection record by database ID.
     *
     * @param id The inspection ID.
     * @return QualityInspectionResponse.
     * @throws ResourceNotFoundException If record not found.
     */
    @Transactional(readOnly = true)
    public QualityInspectionResponse getInspectionById(Long id) {
        QualityInspection inspection = qualityInspectionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("QualityInspection", "id", id));
        return mapToResponse(inspection);
    }

    /**
     * Lists all quality inspection records.
     *
     * @return List of QualityInspectionResponses.
     */
    @Transactional(readOnly = true)
    public List<QualityInspectionResponse> getAllInspections() {
        return qualityInspectionRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Maps QualityInspection entity to response DTO.
     *
     * @param qi QualityInspection entity.
     * @return The response DTO.
     */
    private QualityInspectionResponse mapToResponse(QualityInspection qi) {
        return QualityInspectionResponse.builder()
                .id(qi.getId())
                .inspectionNumber(qi.getInspectionNumber())
                .lotNumber(qi.getMaterialLot().getLotNumber())
                .status(qi.getStatus())
                .purityPercentage(qi.getPurityPercentage())
                .phValue(qi.getPhValue())
                .inspector(qi.getInspector())
                .certificateOfAnalysisNumber(qi.getCertificateOfAnalysisNumber())
                .createdAt(qi.getCreatedAt())
                .build();
    }
}
