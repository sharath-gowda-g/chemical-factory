package com.zs.supplierportal.service;

import com.zs.auth.service.AuthService;
import com.zs.procurement.dto.PurchaseOrderResponse;
import com.zs.procurement.service.PurchaseOrderService;
import com.zs.supplier.dto.SupplierProductResponse;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Supplier self-service portal: a signed-in supplier sees its company profile and the purchase
 * orders the factory has placed with it.
 * <p>
 * The supplier is always derived from the authenticated account, never from request input, so a
 * supplier can only ever see its own orders.
 */
@Service
@RequiredArgsConstructor
public class SupplierPortalService {

    private final AuthService authService;
    private final SupplierService supplierService;
    private final PurchaseOrderService purchaseOrderService;

    @Transactional(readOnly = true)
    public SupplierResponse getProfile(String accountEmail) {
        return supplierService.getSupplierById(authService.getLinkedSupplierId(accountEmail));
    }

    /** The chemicals this supplier is listed for, with its agreed price and maximum supply per order. */
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> getMyCatalog(String accountEmail) {
        return supplierService.getCatalog(authService.getLinkedSupplierId(accountEmail));
    }

    @Transactional(readOnly = true)
    public List<PurchaseOrderResponse> getMyPurchaseOrders(String accountEmail) {
        return purchaseOrderService.getPurchaseOrdersForSupplier(authService.getLinkedSupplierId(accountEmail));
    }

    @Transactional(readOnly = true)
    public PurchaseOrderResponse getMyPurchaseOrder(String accountEmail, Long purchaseOrderId) {
        return purchaseOrderService.getPurchaseOrderForSupplier(purchaseOrderId, authService.getLinkedSupplierId(accountEmail));
    }
}
