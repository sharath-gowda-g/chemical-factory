package com.zs.fulfillment.service;

import com.zs.fulfillment.dto.LotAllocationView;
import com.zs.inventory.model.LotAllocationEntry;
import com.zs.inventory.service.InventoryStockService;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Lot traceability across modules: which sales orders consumed a lot. Lives in the fulfillment
 * (application) layer so the inventory module never depends on the sales module.
 */
@Service
@RequiredArgsConstructor
public class LotTraceService {

    private final InventoryStockService inventoryStockService;
    private final SalesOrderService salesOrderService;

    @Transactional(readOnly = true)
    public List<LotAllocationView> getAllocations(Long lotId) {
        List<LotAllocationEntry> allocations = inventoryStockService.getAllocationsForLot(lotId);
        Map<Long, SalesOrderLine> lines = salesOrderService.getLinesById(
                allocations.stream().map(LotAllocationEntry::getSalesOrderLineId).toList());
        return allocations.stream().map(a -> {
            SalesOrderLine line = lines.get(a.getSalesOrderLineId());
            return LotAllocationView.builder()
                    .id(a.getId())
                    .salesOrderLineId(a.getSalesOrderLineId())
                    .salesOrderId(line != null ? line.getSalesOrder().getId() : null)
                    .salesOrderNumber(line != null ? line.getSalesOrder().getOrderNumber() : null)
                    .quantity(a.getQuantity())
                    .unitCost(a.getUnitCost())
                    .allocatedAt(a.getAllocatedAt())
                    .build();
        }).toList();
    }
}
