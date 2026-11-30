package com.zs.product.service;

import com.zs.common.enums.ProductType;
import com.zs.common.tax.GstRates;
import com.zs.product.dto.ProductUpdateRequest;
import com.zs.audit.Audited;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.StockLevel;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for product master data.
 */
@Service
@RequiredArgsConstructor
public class ProductService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    private final ProductRepository productRepository;
    private final InventoryStockService inventoryStockService;

    /**
     * Creates and persists a new product record after uniqueness checks and applying smart defaults.
     *
     * @param request The product request DTO.
     * @return The created ProductResponse.
     * @throws DuplicateResourceException If a product with the same code already exists.
     */
    @Transactional
    @Audited(action = "PRODUCT_CREATED", entityType = "Product", details = "#result.code + ' ' + #result.name")
    public ProductResponse createProduct(ProductRequest request) {
        if (productRepository.existsByCode(request.getCode())) {
            throw new DuplicateResourceException("Product", "code", request.getCode());
        }

        BigDecimal rawMatCost = request.getRawMaterialCost() != null ? request.getRawMaterialCost() : BigDecimal.ZERO;
        BigDecimal prodCost = request.getProductionCost() != null ? request.getProductionCost() : BigDecimal.ZERO;
        BigDecimal stdCost = (request.getStandardCost() != null && request.getStandardCost().compareTo(BigDecimal.ZERO) > 0)
                ? request.getStandardCost()
                : rawMatCost.add(prodCost);

        Product product = Product.builder()
                .code(request.getCode().trim().toUpperCase())
                .name(request.getName().trim())
                .unitOfMeasure(request.getUnitOfMeasure() != null ? request.getUnitOfMeasure() : UnitOfMeasure.LITER)
                .safetyStockQuantity(request.getSafetyStockQuantity() != null ? request.getSafetyStockQuantity() : BigDecimal.ZERO)
                .rawMaterialCost(rawMatCost)
                .productionCost(prodCost)
                .standardCost(stdCost)
                .benchmarkSellingPrice(request.getBenchmarkSellingPrice() != null ? request.getBenchmarkSellingPrice() : BigDecimal.ZERO)
                .rawMaterialsDescription(request.getRawMaterialsDescription())
                .productType(request.getProductType() != null ? request.getProductType() : ProductType.BOTH)
                .hsnCode(blankToNull(request.getHsnCode()))
                .gstRate(GstRates.require(request.getGstRate() != null ? request.getGstRate() : GstRates.DEFAULT))
                .isActive(true)
                .build();

        Product saved = productRepository.save(product);
        return mapToResponse(saved);
    }

    /**
     * Updates a product's name, costs, prices, description and active flag. Code and unit of measure
     * never change. Deactivating a product blocks new orders and hides it from the customer catalog.
     *
     * @throws ResourceNotFoundException If product is not found.
     */
    @Transactional
    @Audited(action = "PRODUCT_UPDATED", entityType = "Product",
            details = "#result.code + ': cost ' + #request.rawMaterialCost + '+' + #request.productionCost"
                    + " + ' sell ' + #request.benchmarkSellingPrice + (#request.active ? '' : ' (INACTIVE)')")
    public ProductResponse updateProduct(Long id, ProductUpdateRequest request) {
        Product product = getProductEntity(id);
        product.setName(request.getName().trim());
        product.setRawMaterialCost(request.getRawMaterialCost());
        product.setProductionCost(request.getProductionCost());
        product.setStandardCost(request.getStandardCost());
        product.setBenchmarkSellingPrice(request.getBenchmarkSellingPrice());
        if (request.getSafetyStockQuantity() != null) {
            product.setSafetyStockQuantity(request.getSafetyStockQuantity());
        }
        product.setRawMaterialsDescription(request.getRawMaterialsDescription());
        if (request.getProductType() != null) {
            product.setProductType(request.getProductType());
        }
        if (request.getHsnCode() != null) {
            product.setHsnCode(blankToNull(request.getHsnCode()));
        }
        if (request.getGstRate() != null) {
            product.setGstRate(GstRates.require(request.getGstRate()));
        }
        product.setIsActive(request.getActive());
        return mapToResponse(productRepository.save(product));
    }

    /**
     * Seeds the fixed factory production chemical catalog if repository is empty.
     */
    @Transactional
    public void seedDefaultProductsIfEmpty() {
        if (productRepository.count() > 0) {
            return;
        }

        List<Product> defaults = List.of(
                Product.builder()
                        .code("CHEM-HCL-37")
                        .name("Hydrochloric Acid 37% (Industrial Grade)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("8.00"))
                        .productionCost(new BigDecimal("4.00"))
                        .standardCost(new BigDecimal("12.00"))
                        .benchmarkSellingPrice(new BigDecimal("18.00"))
                        .rawMaterialsDescription("Chlorine Gas + Hydrogen Gas (Direct Synthesis)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-H2SO4-98")
                        .name("Sulfuric Acid 98% (Technical Grade)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("14.00"))
                        .productionCost(new BigDecimal("6.00"))
                        .standardCost(new BigDecimal("20.00"))
                        .benchmarkSellingPrice(new BigDecimal("28.00"))
                        .rawMaterialsDescription("Elemental Sulfur + Catalytic Air Oxidation (DCDA)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-NAOH-48")
                        .name("Caustic Soda Lye 48% (Sodium Hydroxide)")
                        .unitOfMeasure(UnitOfMeasure.KG)
                        .rawMaterialCost(new BigDecimal("16.00"))
                        .productionCost(new BigDecimal("7.00"))
                        .standardCost(new BigDecimal("23.00"))
                        .benchmarkSellingPrice(new BigDecimal("32.00"))
                        .rawMaterialsDescription("Vacuum Salt Brine (Membrane Chlor-Alkali)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-ETHANOL-99")
                        .name("Ethanol Absolute 99.9% (Pharma / Solvent Grade)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("40.00"))
                        .productionCost(new BigDecimal("10.00"))
                        .standardCost(new BigDecimal("50.00"))
                        .benchmarkSellingPrice(new BigDecimal("65.00"))
                        .rawMaterialsDescription("Rectified Spirit 96% (Molecular Sieve Dehydration)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-HNO3-68")
                        .name("Nitric Acid 68% (Reagent Grade)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("24.00"))
                        .productionCost(new BigDecimal("9.00"))
                        .standardCost(new BigDecimal("33.00"))
                        .benchmarkSellingPrice(new BigDecimal("45.00"))
                        .rawMaterialsDescription("Anhydrous Ammonia + Catalyst (Ostwald Process)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-NAOCL-12")
                        .name("Sodium Hypochlorite 12% (Industrial Disinfectant)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("7.00"))
                        .productionCost(new BigDecimal("3.50"))
                        .standardCost(new BigDecimal("10.50"))
                        .benchmarkSellingPrice(new BigDecimal("16.00"))
                        .rawMaterialsDescription("Caustic Soda Lye + Chlorine Gas Absorption")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-CH3COOH-99")
                        .name("Acetic Acid Glacial 99.8%")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("30.00"))
                        .productionCost(new BigDecimal("10.00"))
                        .standardCost(new BigDecimal("40.00"))
                        .benchmarkSellingPrice(new BigDecimal("55.00"))
                        .rawMaterialsDescription("Methanol + Carbon Monoxide (Carbonylation)")
                        .isActive(true)
                        .build(),
                Product.builder()
                        .code("CHEM-H2O2-50")
                        .name("Hydrogen Peroxide 50% (Industrial Grade)")
                        .unitOfMeasure(UnitOfMeasure.LITER)
                        .rawMaterialCost(new BigDecimal("18.00"))
                        .productionCost(new BigDecimal("7.00"))
                        .standardCost(new BigDecimal("25.00"))
                        .benchmarkSellingPrice(new BigDecimal("35.00"))
                        .rawMaterialsDescription("Anthraquinone Working Solution + H2 + O2")
                        .isActive(true)
                        .build()
        );

        productRepository.saveAll(defaults);
    }

    /**
     * Looks up a product by its ID.
     *
     * @param id The product database ID.
     * @return ProductResponse for the matching product.
     * @throws ResourceNotFoundException If product is not found.
     */
    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        return mapToResponse(product);
    }

    /**
     * Looks up a product by its unique SKU code.
     *
     * @param code The SKU code string.
     * @return ProductResponse for the matching product.
     * @throws ResourceNotFoundException If product is not found.
     */
    @Transactional(readOnly = true)
    public ProductResponse getProductByCode(String code) {
        Product product = productRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "code", code));
        return mapToResponse(product);
    }

    /**
     * Retrieves all products in the catalog.
     *
     * @return List of all ProductResponses.
     */
    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts() {
        Map<Long, StockLevel> stock = inventoryStockService.getStockLevelsForAllProducts();
        return productRepository.findAll(OLDEST_FIRST).stream()
                .map(p -> mapToResponse(p, stock.getOrDefault(p.getId(), StockLevel.EMPTY)))
                .collect(Collectors.toList());
    }

    /**
     * Active products offered in the customer portal catalog.
     *
     * @return List of active ProductResponses.
     */
    @Transactional(readOnly = true)
    public List<ProductResponse> getActiveCatalog() {
        Map<Long, StockLevel> stock = inventoryStockService.getStockLevelsForAllProducts();
        return productRepository.findByIsActiveTrueOrderByIdAsc().stream()
                .filter(p -> p.getProductType().canBeSold())
                .map(p -> mapToResponse(p, stock.getOrDefault(p.getId(), StockLevel.EMPTY)))
                .collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ module API for other modules

    /**
     * Sets a made product's raw material cost per unit to its recipe cost, so order costing and
     * profit projections use what the ingredients actually cost.
     */
    @Transactional
    public void updateRawMaterialCostFromRecipe(Long productId, BigDecimal costPerUnit) {
        Product product = getProductEntity(productId);
        product.setRawMaterialCost(costPerUnit);
        product.setStandardCost(costPerUnit.add(product.getProductionCost() != null ? product.getProductionCost() : BigDecimal.ZERO));
        productRepository.save(product);
    }

    /**
     * Loads a product entity for use by other modules (e.g. to reference it from an order).
     *
     * @throws ResourceNotFoundException If product is not found.
     */
    @Transactional(readOnly = true)
    public Product getProductEntity(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
    }

    /**
     * Loads a product and row-locks it for the rest of the transaction, so that concurrent work on
     * the same chemical (e.g. automatic sourcing for two simultaneous orders) runs one at a time.
     *
     * @throws ResourceNotFoundException If product is not found.
     */
    @Transactional
    public Product lockProductForUpdate(Long id) {
        return productRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
    }

    /**
     * Maps a Product entity to a ProductResponse DTO with physical warehouse lot totals.
     *
     * @param p The Product entity.
     * @return Mapped ProductResponse.
     */
    private ProductResponse mapToResponse(Product p) {
        return mapToResponse(p, inventoryStockService.getStockLevel(p.getId()));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private ProductResponse mapToResponse(Product p, StockLevel stock) {
        BigDecimal availableStock = stock.released();
        BigDecimal quarantineStock = stock.quarantine();

        return ProductResponse.builder()
                .id(p.getId())
                .code(p.getCode())
                .name(p.getName())
                .unitOfMeasure(p.getUnitOfMeasure())
                .safetyStockQuantity(p.getSafetyStockQuantity())
                .rawMaterialCost(p.getRawMaterialCost())
                .productionCost(p.getProductionCost())
                .standardCost(p.getStandardCost())
                .benchmarkSellingPrice(p.getBenchmarkSellingPrice())
                .rawMaterialsDescription(p.getRawMaterialsDescription())
                .productType(p.getProductType())
                .hsnCode(p.getHsnCode())
                .gstRate(p.getGstRate())
                .availableStock(availableStock)
                .quarantineStock(quarantineStock)
                .totalStock(availableStock.add(quarantineStock))
                .isActive(p.getIsActive())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }
}
