package com.zs.inventory.dto;

import com.zs.common.enums.GoodsReceiptStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GoodsReceiptResponse {

    private Long id;
    private String grnNumber;
    private Long purchaseOrderId;
    private String poNumber;
    private LocalDate receiptDate;
    private String receivedBy;
    private GoodsReceiptStatus status;
    private String notes;
    private List<MaterialLotResponse> lots;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
