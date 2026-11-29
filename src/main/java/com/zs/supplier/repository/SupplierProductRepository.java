package com.zs.supplier.repository;

import com.zs.supplier.model.SupplierProduct;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Supplier catalog entries. Only the supplier module may use it.
 */
@Repository
public interface SupplierProductRepository extends JpaRepository<SupplierProduct, Long> {

    @EntityGraph(attributePaths = {"supplier", "product"})
    List<SupplierProduct> findBySupplierIdOrderByProductCodeAsc(Long supplierId);

    /** Every supplier's offer for one chemical, with supplier and product fetched. */
    @EntityGraph(attributePaths = {"supplier", "product"})
    List<SupplierProduct> findByProductId(Long productId);

    @EntityGraph(attributePaths = {"supplier", "product"})
    Optional<SupplierProduct> findBySupplierIdAndProductId(Long supplierId, Long productId);
}
