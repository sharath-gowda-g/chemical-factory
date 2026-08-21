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

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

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

    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        return mapToResponse(product);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductByCode(String code) {
        Product product = productRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "code", code));
        return mapToResponse(product);
    }

    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts() {
        return productRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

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
