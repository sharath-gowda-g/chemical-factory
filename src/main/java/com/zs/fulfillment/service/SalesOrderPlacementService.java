package com.zs.fulfillment.service;

import com.zs.procurement.dto.SourcingOutcome;
import com.zs.procurement.service.ProcurementPlanningService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places a sales order and immediately sources any raw material shortage it creates.
 * <p>
 * This application service coordinates the sales and procurement modules so that neither has to
 * depend on the other for this workflow. Order creation and automatic purchase orders run in one
 * transaction: either both are saved or neither is.
 */
@Service
@RequiredArgsConstructor
public class SalesOrderPlacementService {

    private final SalesOrderService salesOrderService;
    private final ProcurementPlanningService procurementPlanningService;

    /**
     * Order placed by factory staff: the response includes the sourcing outcome (purchase orders
     * placed and any shortage no supplier could cover).
     */
    @Transactional
    public SalesOrderResponse placeStaffOrder(SalesOrderRequest request) {
        SalesOrderResponse order = salesOrderService.createSalesOrder(request);
        SourcingOutcome outcome = procurementPlanningService.sourceShortageForNewOrder(order.getId());
        order.setProcurementMessage(outcome.message());
        order.setAutoPurchaseOrderNumbers(outcome.purchaseOrderNumbers());
        order.setProductionBatchNumbers(outcome.productionBatchNumbers());
        return order;
    }

    /**
     * Order placed by a customer in the self-service portal: sourcing runs the same way, but
     * supplier names, prices and shortages are internal and are not returned to the customer.
     */
    @Transactional
    public SalesOrderResponse placeCustomerOrder(SalesOrderRequest request) {
        SalesOrderResponse order = salesOrderService.createSalesOrder(request);
        procurementPlanningService.sourceShortageForNewOrder(order.getId());
        return order;
    }
}
