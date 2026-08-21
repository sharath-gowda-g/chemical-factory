package com.zs.product.service;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for product master data.
 */
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    /**
     * Creates and persists a new product record after uniqueness checks and applying smart defaults.
     *
     * @param request The product request DTO.
     * @return The created ProductResponse.
     * @throws DuplicateResourceException If a product with the same code already exists.
     */
    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        if (productRepository.existsByCode(request.getCode())) {
            throw new DuplicateResourceException("Product", "code", request.getCode());
        }

        Product product = Product.builder()
                .code(request.getCode().trim().toUpperCase())
                .name(request.getName().trim())
                .casNumber(request.getCasNumber())
                .unitOfMeasure(request.getUnitOfMeasure() != null ? request.getUnitOfMeasure() : UnitOfMeasure.LITER)
                .safetyStockQuantity(request.getSafetyStockQuantity() != null ? request.getSafetyStockQuantity() : BigDecimal.ZERO)
                .standardCost(request.getStandardCost() != null ? request.getStandardCost() : BigDecimal.ZERO)
                .isActive(true)
                .build();

        Product saved = productRepository.save(product);
        return mapToResponse(saved);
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
        return productRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Helper method to map a Product entity to a ProductResponse DTO.
     *
     * @param p The Product entity.
     * @return Mapped ProductResponse.
     */
    private ProductResponse mapToResponse(Product p) {
        return ProductResponse.builder()
                .id(p.getId())
                .code(p.getCode())
                .name(p.getName())
                .casNumber(p.getCasNumber())
                .unitOfMeasure(p.getUnitOfMeasure())
                .safetyStockQuantity(p.getSafetyStockQuantity())
                .standardCost(p.getStandardCost())
                .isActive(p.getIsActive())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }
}
