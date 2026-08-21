package com.zs.inventory.service;

import com.zs.common.enums.GoodsReceiptStatus;
import com.zs.common.enums.LotStatus;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.dto.GoodsReceiptItemRequest;
import com.zs.inventory.dto.GoodsReceiptRequest;
import com.zs.inventory.dto.GoodsReceiptResponse;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.model.GoodsReceipt;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.GoodsReceiptRepository;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderItem;
import com.zs.procurement.repository.PurchaseOrderRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for goods receipt and internal lot tracking.
 */
@Service
@RequiredArgsConstructor
public class GoodsReceiptService {

    private final GoodsReceiptRepository goodsReceiptRepository;
    private final MaterialLotRepository materialLotRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ProductRepository productRepository;

    /**
     * Records a goods receipt against a PO, updates PO received quantities, auto-generates internal chemical lot numbers, and places materials in Quarantine.
     *
     * @param request The goods receipt payload.
     * @return Created GoodsReceiptResponse.
     * @throws DuplicateResourceException If grnNumber already exists.
     * @throws ResourceNotFoundException  If purchaseOrderId or any productId is invalid.
     */
    @Transactional
    public GoodsReceiptResponse createGoodsReceipt(GoodsReceiptRequest request) {
        if (goodsReceiptRepository.existsByGrnNumber(request.getGrnNumber())) {
            throw new DuplicateResourceException("GoodsReceipt", "grnNumber", request.getGrnNumber());
        }

        PurchaseOrder po = purchaseOrderRepository.findById(request.getPurchaseOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("PurchaseOrder", "id", request.getPurchaseOrderId()));

        LocalDate receiptDate = request.getReceiptDate() != null ? request.getReceiptDate() : LocalDate.now();

        GoodsReceipt goodsReceipt = GoodsReceipt.builder()
                .grnNumber(request.getGrnNumber().trim().toUpperCase())
                .purchaseOrder(po)
                .receiptDate(receiptDate)
                .receivedBy(request.getReceivedBy() != null ? request.getReceivedBy() : "WAREHOUSE_OPERATOR")
                .status(GoodsReceiptStatus.RECEIVED)
                .notes(request.getNotes())
                .lots(new ArrayList<>())
                .build();

        int itemIndex = 1;
        for (GoodsReceiptItemRequest itemReq : request.getItems()) {
            Product product = productRepository.findById(itemReq.getProductId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product", "id", itemReq.getProductId()));

            for (PurchaseOrderItem poItem : po.getItems()) {
                if (poItem.getProduct().getId().equals(product.getId())) {
                    poItem.setReceivedQuantity(poItem.getReceivedQuantity().add(itemReq.getQuantity()));
                    break;
                }
            }

            String lotNumber = String.format("LOT-%s-%s-%02d",
                    product.getCode().replace(" ", "-"),
                    request.getGrnNumber().replace(" ", "-"),
                    itemIndex++);

            MaterialLot lot = MaterialLot.builder()
                    .lotNumber(lotNumber)
                    .supplierLotNumber(itemReq.getSupplierLotNumber() != null ? itemReq.getSupplierLotNumber() : "SUPP-LOT-PENDING")
                    .product(product)
                    .goodsReceipt(goodsReceipt)
                    .quantity(itemReq.getQuantity())
                    .unit(itemReq.getUnit() != null ? itemReq.getUnit() : product.getUnitOfMeasure())
                    .status(LotStatus.QUARANTINE)
                    .location("Quarantine Warehouse Zone")
                    .manufacturingDate(itemReq.getManufacturingDate())
                    .expiryDate(itemReq.getExpiryDate() != null ? itemReq.getExpiryDate() : receiptDate.plusYears(2))
                    .build();

            goodsReceipt.getLots().add(lot);
        }

        GoodsReceipt saved = goodsReceiptRepository.save(goodsReceipt);
        return mapToResponse(saved);
    }

    /**
     * Looks up a goods receipt by database ID.
     *
     * @param id Goods receipt ID.
     * @return GoodsReceiptResponse.
     * @throws ResourceNotFoundException If GRN not found.
     */
    @Transactional(readOnly = true)
    public GoodsReceiptResponse getGoodsReceiptById(Long id) {
        GoodsReceipt gr = goodsReceiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("GoodsReceipt", "id", id));
        return mapToResponse(gr);
    }

    /**
     * Looks up a goods receipt by GRN number.
     *
     * @param grnNumber GRN number string.
     * @return GoodsReceiptResponse.
     * @throws ResourceNotFoundException If GRN not found.
     */
    @Transactional(readOnly = true)
    public GoodsReceiptResponse getGoodsReceiptByGrnNumber(String grnNumber) {
        GoodsReceipt gr = goodsReceiptRepository.findByGrnNumber(grnNumber)
                .orElseThrow(() -> new ResourceNotFoundException("GoodsReceipt", "grnNumber", grnNumber));
        return mapToResponse(gr);
    }

    /**
     * Lists all goods receipts.
     *
     * @return List of GoodsReceiptResponses.
     */
    @Transactional(readOnly = true)
    public List<GoodsReceiptResponse> getAllGoodsReceipts() {
        return goodsReceiptRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Lists all chemical lots currently tracked across warehouse zones.
     *
     * @return List of MaterialLotResponses.
     */
    @Transactional(readOnly = true)
    public List<MaterialLotResponse> getAllLots() {
        return materialLotRepository.findAll().stream()
                .map(this::mapLotToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Retrieves a chemical lot by its database ID.
     *
     * @param id MaterialLot ID.
     * @return MaterialLotResponse.
     * @throws ResourceNotFoundException If lot not found.
     */
    @Transactional(readOnly = true)
    public MaterialLotResponse getLotById(Long id) {
        MaterialLot lot = materialLotRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MaterialLot", "id", id));
        return mapLotToResponse(lot);
    }

    /**
     * Maps GoodsReceipt entity to response DTO.
     *
     * @param gr GoodsReceipt entity.
     * @return Response DTO.
     */
    private GoodsReceiptResponse mapToResponse(GoodsReceipt gr) {
        List<MaterialLotResponse> lotResponses = gr.getLots().stream()
                .map(this::mapLotToResponse)
                .collect(Collectors.toList());

        return GoodsReceiptResponse.builder()
                .id(gr.getId())
                .grnNumber(gr.getGrnNumber())
                .purchaseOrderId(gr.getPurchaseOrder().getId())
                .poNumber(gr.getPurchaseOrder().getPoNumber())
                .receiptDate(gr.getReceiptDate())
                .receivedBy(gr.getReceivedBy())
                .status(gr.getStatus())
                .notes(gr.getNotes())
                .lots(lotResponses)
                .createdAt(gr.getCreatedAt())
                .updatedAt(gr.getUpdatedAt())
                .build();
    }

    /**
     * Maps MaterialLot entity to response DTO.
     *
     * @param lot MaterialLot entity.
     * @return Response DTO.
     */
    private MaterialLotResponse mapLotToResponse(MaterialLot lot) {
        return MaterialLotResponse.builder()
                .id(lot.getId())
                .lotNumber(lot.getLotNumber())
                .supplierLotNumber(lot.getSupplierLotNumber())
                .productId(lot.getProduct().getId())
                .productCode(lot.getProduct().getCode())
                .productName(lot.getProduct().getName())
                .quantity(lot.getQuantity())
                .unit(lot.getUnit())
                .status(lot.getStatus())
                .location(lot.getLocation())
                .manufacturingDate(lot.getManufacturingDate())
                .expiryDate(lot.getExpiryDate())
                .createdAt(lot.getCreatedAt())
                .updatedAt(lot.getUpdatedAt())
                .build();
    }
}
