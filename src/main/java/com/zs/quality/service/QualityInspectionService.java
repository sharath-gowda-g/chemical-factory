package com.zs.quality.service;

import com.zs.common.enums.InspectionStatus;
import com.zs.common.enums.LotStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.quality.dto.QualityInspectionRequest;
import com.zs.quality.dto.QualityInspectionResponse;
import com.zs.quality.model.QualityInspection;
import com.zs.quality.repository.QualityInspectionRepository;
import lombok.RequiredArgsConstructor;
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

    private final QualityInspectionRepository qualityInspectionRepository;
    private final MaterialLotRepository materialLotRepository;
    private final ProductRepository productRepository;

    /**
     * Records a chemical test inspection. If PASSED:
     * 1. Updates MaterialLot status to RELEASED.
     * 2. Moves lot location to Main Chemical Warehouse.
     * 3. Generates Certificate of Analysis (COA) number.
     * 4. Increments available factory inventory stock.
     * If FAILED: marks lot REJECTED and moves to hazardous quarantine isolation.
     *
     * @param request Quality inspection request payload.
     * @return QualityInspectionResponse.
     * @throws DuplicateResourceException If inspectionNumber already exists.
     * @throws ResourceNotFoundException  If materialLotId is invalid.
     */
    @Transactional
    public QualityInspectionResponse createInspection(QualityInspectionRequest request) {
        if (qualityInspectionRepository.existsByInspectionNumber(request.getInspectionNumber())) {
            throw new DuplicateResourceException("QualityInspection", "inspectionNumber", request.getInspectionNumber());
        }

        MaterialLot lot = materialLotRepository.findById(request.getMaterialLotId())
                .orElseThrow(() -> new ResourceNotFoundException("MaterialLot", "id", request.getMaterialLotId()));

        InspectionStatus inspectionStatus = request.getStatus() != null ? request.getStatus() : InspectionStatus.PASSED;

        String coaNumber = null;
        if (inspectionStatus == InspectionStatus.PASSED) {
            lot.setStatus(LotStatus.RELEASED);
            lot.setLocation("Main Chemical Warehouse Bay-1");
            coaNumber = "COA-" + request.getInspectionNumber().trim().toUpperCase();

            Product product = lot.getProduct();
            product.setSafetyStockQuantity(product.getSafetyStockQuantity().add(lot.getQuantity()));
            productRepository.save(product);
        } else {
            lot.setStatus(LotStatus.REJECTED);
            lot.setLocation("Hazmat Quarantine Rejection Vault");
        }
        materialLotRepository.save(lot);

        QualityInspection inspection = QualityInspection.builder()
                .inspectionNumber(request.getInspectionNumber().trim().toUpperCase())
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
        return qualityInspectionRepository.findAll().stream()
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
                .materialLotId(qi.getMaterialLot().getId())
                .lotNumber(qi.getMaterialLot().getLotNumber())
                .productId(qi.getMaterialLot().getProduct().getId())
                .productCode(qi.getMaterialLot().getProduct().getCode())
                .productName(qi.getMaterialLot().getProduct().getName())
                .inspectionDate(qi.getInspectionDate())
                .inspector(qi.getInspector())
                .status(qi.getStatus())
                .purityPercentage(qi.getPurityPercentage())
                .phValue(qi.getPhValue())
                .certificateOfAnalysisNumber(qi.getCertificateOfAnalysisNumber())
                .remarks(qi.getRemarks())
                .createdAt(qi.getCreatedAt())
                .updatedAt(qi.getUpdatedAt())
                .build();
    }
}
