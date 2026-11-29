package com.zs.system.service;

import com.zs.audit.Audited;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Service providing database reset capabilities for clean testing and demonstration environments.
 */
@Service
@RequiredArgsConstructor
public class SystemResetService {

    private static final List<String> RESTARTED_SEQUENCES = List.of(
            "customers_id_seq", "suppliers_id_seq", "sales_order_number_seq", "purchase_order_number_seq");

    @PersistenceContext
    private final EntityManager entityManager;
    private final com.zs.product.service.ProductService productService;

    /**
     * Resets all factory transaction and master data, clearing tables and resetting identity sequences.
     * <p>
     * User accounts are kept, except supplier portal logins (their suppliers are removed); customer
     * logins are unlinked from the removed customers.
     */
    @Transactional
    @Audited(action = "SYSTEM_RESET", entityType = "System", entityId = "'all'",
            details = "'Operational data, customers, suppliers and supplier logins cleared; catalog re-seeded'")
    public void resetAllData() {
        // Operational data first. None of these tables is referenced by users, so CASCADE stays contained.
        execute("TRUNCATE TABLE stock_movements, lot_allocations, quality_inspections, material_lots, "
                + "purchase_order_lines, purchase_orders, material_requirements, sales_order_lines, sales_orders, "
                + "supplier_products, products RESTART IDENTITY CASCADE");
        // Customers and suppliers are referenced by user accounts: a CASCADE truncate would follow those
        // foreign keys and wipe every user. Unlink / remove the dependent logins, then delete.
        execute("UPDATE users SET customer_id = NULL WHERE customer_id IS NOT NULL");
        execute("DELETE FROM users WHERE supplier_id IS NOT NULL");
        execute("DELETE FROM customers");
        execute("DELETE FROM suppliers");
        for (String sequence : RESTARTED_SEQUENCES) {
            execute("ALTER SEQUENCE " + sequence + " RESTART WITH 1");
        }
        productService.seedDefaultProductsIfEmpty();
    }

    private void execute(String sql) {
        entityManager.createNativeQuery(sql).executeUpdate();
    }
}
