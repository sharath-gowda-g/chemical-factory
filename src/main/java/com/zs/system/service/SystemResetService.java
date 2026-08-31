package com.zs.system.service;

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
     * Resets all factory transaction and master data, truncating tables and resetting identity sequences.
     */
    @Transactional
    public void resetAllData() {
        entityManager.createNativeQuery(
                "TRUNCATE TABLE quality_inspections, material_lots, purchase_orders, material_requirements, sales_orders, products, customers, suppliers RESTART IDENTITY CASCADE"
        ).executeUpdate();
        productService.seedDefaultProductsIfEmpty();
    }
}
