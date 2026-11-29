package com.zs.system.service;

import com.zs.audit.Audited;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service providing database reset capabilities for clean testing and demonstration environments.
 */
@Service
@RequiredArgsConstructor
public class SystemResetService {

    @PersistenceContext
    private final EntityManager entityManager;
    private final com.zs.product.service.ProductService productService;

    /**
     * Resets all factory transaction and master data, clearing tables and resetting identity sequences.
     * <p>
     * User accounts are kept, except supplier portal logins: they belong to supplier companies that
     * the reset removes. Suppliers are deleted (not truncated with CASCADE) because a CASCADE truncate
     * would follow the users &rarr; suppliers foreign key and wipe every user account.
     */
    @Transactional
    @Audited(action = "SYSTEM_RESET", entityType = "System", entityId = "'all'",
            details = "'Operational data, suppliers and supplier logins cleared; catalog re-seeded'")
    public void resetAllData() {
        entityManager.createNativeQuery(
                "TRUNCATE TABLE quality_inspections, material_lots, purchase_orders, material_requirements, sales_orders, supplier_products, products, customers RESTART IDENTITY CASCADE"
        ).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM users WHERE supplier_id IS NOT NULL").executeUpdate();
        entityManager.createNativeQuery("DELETE FROM suppliers").executeUpdate();
        entityManager.createNativeQuery("ALTER SEQUENCE suppliers_id_seq RESTART WITH 1").executeUpdate();
        productService.seedDefaultProductsIfEmpty();
    }
}
