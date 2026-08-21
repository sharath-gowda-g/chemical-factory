package com.zs.inventory.controller;

import com.zs.common.response.ApiResponse;
import com.zs.inventory.dto.GoodsReceiptRequest;
import com.zs.inventory.dto.GoodsReceiptResponse;
import com.zs.inventory.dto.MaterialLotResponse;
import com.zs.inventory.service.GoodsReceiptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for receiving supplier shipments and tracking chemical lots.
 */
@RestController
@RequestMapping("/api/v1/goods-receipts")
@RequiredArgsConstructor
@Tag(name = "Goods Receipt & Lot Tracking", description = "Operations for receiving PO materials and tracking chemical lots")
public class GoodsReceiptController {

    private final GoodsReceiptService goodsReceiptService;

    /**
     * Receives a raw material shipment against a Purchase Order, generates internal lot numbers, and places materials in Quarantine.
     *
     * @param request Goods receipt payload.
     * @return ApiResponse containing the created GoodsReceiptResponse.
     */
    @PostMapping
    @Operation(summary = "Receive raw material shipment against a Purchase Order")
    public ResponseEntity<ApiResponse<GoodsReceiptResponse>> createGoodsReceipt(@Valid @RequestBody GoodsReceiptRequest request) {
        GoodsReceiptResponse response = goodsReceiptService.createGoodsReceipt(request);
        return new ResponseEntity<>(
                ApiResponse.success("Goods receipt recorded successfully. Material placed in Quarantine.", response),
                HttpStatus.CREATED
        );
    }

    /**
     * Retrieves a goods receipt by database ID.
     *
     * @param id The goods receipt ID.
     * @return ApiResponse containing GoodsReceiptResponse.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get goods receipt by ID")
    public ResponseEntity<ApiResponse<GoodsReceiptResponse>> getGoodsReceiptById(@PathVariable Long id) {
        GoodsReceiptResponse response = goodsReceiptService.getGoodsReceiptById(id);
        return ResponseEntity.ok(ApiResponse.success("Goods receipt retrieved successfully", response));
    }

    /**
     * Retrieves a goods receipt by GRN number.
     *
     * @param grnNumber The GRN number string (e.g. GRN-2026-001).
     * @return ApiResponse containing GoodsReceiptResponse.
     */
    @GetMapping("/grn/{grnNumber}")
    @Operation(summary = "Get goods receipt by GRN number")
    public ResponseEntity<ApiResponse<GoodsReceiptResponse>> getGoodsReceiptByGrnNumber(@PathVariable String grnNumber) {
        GoodsReceiptResponse response = goodsReceiptService.getGoodsReceiptByGrnNumber(grnNumber);
        return ResponseEntity.ok(ApiResponse.success("Goods receipt retrieved successfully", response));
    }

    /**
     * Lists all goods receipt notes.
     *
     * @return ApiResponse containing list of GoodsReceiptResponse.
     */
    @GetMapping
    @Operation(summary = "List all goods receipts")
    public ResponseEntity<ApiResponse<List<GoodsReceiptResponse>>> getAllGoodsReceipts() {
        List<GoodsReceiptResponse> response = goodsReceiptService.getAllGoodsReceipts();
        return ResponseEntity.ok(ApiResponse.success("All goods receipts retrieved successfully", response));
    }

    /**
     * Lists all chemical material lots across the factory with their status (QUARANTINE, RELEASED, REJECTED).
     *
     * @return ApiResponse containing list of MaterialLotResponse.
     */
    @GetMapping("/lots")
    @Operation(summary = "List all material lots across the factory")
    public ResponseEntity<ApiResponse<List<MaterialLotResponse>>> getAllLots() {
        List<MaterialLotResponse> response = goodsReceiptService.getAllLots();
        return ResponseEntity.ok(ApiResponse.success("All chemical lots retrieved successfully", response));
    }

    /**
     * Retrieves a single chemical lot by its database ID.
     *
     * @param id The material lot ID.
     * @return ApiResponse containing MaterialLotResponse.
     */
    @GetMapping("/lots/{id}")
    @Operation(summary = "Get material lot details by ID")
    public ResponseEntity<ApiResponse<MaterialLotResponse>> getLotById(@PathVariable Long id) {
        MaterialLotResponse response = goodsReceiptService.getLotById(id);
        return ResponseEntity.ok(ApiResponse.success("Material lot retrieved successfully", response));
    }
}
