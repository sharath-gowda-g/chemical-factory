package com.zs.product;

import org.springframework.data.domain.Sort;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.StockLevel;
import com.zs.product.dto.ProductRequest;
import com.zs.product.dto.ProductResponse;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.product.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private InventoryStockService inventoryStockService;

    @InjectMocks
    private ProductService productService;

    private Product product;
    private ProductRequest productRequest;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(new BigDecimal("500.00"))
                .standardCost(new BigDecimal("15.50"))
                .isActive(true)
                .build();
        product.setId(1L);

        productRequest = ProductRequest.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(new BigDecimal("500.00"))
                .standardCost(new BigDecimal("15.50"))
                .build();
    }

    @Test
    @DisplayName("Should create and return product when code is unique")
    void createProduct_success() {
        when(productRepository.existsByCode("CHEM-HCL-37")).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenReturn(product);
        when(inventoryStockService.getStockLevel(1L)).thenReturn(StockLevel.EMPTY);

        ProductResponse response = productService.createProduct(productRequest);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getName()).isEqualTo("Hydrochloric Acid 37%");
        assertThat(response.getUnitOfMeasure()).isEqualTo(UnitOfMeasure.LITER);
        assertThat(response.getTotalStock()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(productRepository).save(any(Product.class));
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when product code already exists")
    void createProduct_duplicateCode_throwsException() {
        when(productRepository.existsByCode("CHEM-HCL-37")).thenReturn(true);

        assertThatThrownBy(() -> productService.createProduct(productRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("CHEM-HCL-37");
    }

    @Test
    @DisplayName("Should retrieve product by ID successfully")
    void getProductById_success() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(inventoryStockService.getStockLevel(1L))
                .thenReturn(new StockLevel(new BigDecimal("300.00"), new BigDecimal("200.00")));

        ProductResponse response = productService.getProductById(1L);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getAvailableStock()).isEqualByComparingTo("300.00");
        assertThat(response.getQuarantineStock()).isEqualByComparingTo("200.00");
        assertThat(response.getTotalStock()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when product ID is invalid")
    void getProductById_notFound_throwsException() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product");
    }

    @Test
    @DisplayName("Should retrieve product by SKU code")
    void getProductByCode_success() {
        when(productRepository.findByCode("CHEM-HCL-37")).thenReturn(Optional.of(product));
        when(inventoryStockService.getStockLevel(1L)).thenReturn(StockLevel.EMPTY);

        ProductResponse response = productService.getProductByCode("CHEM-HCL-37");

        assertThat(response).isNotNull();
        assertThat(response.getCode()).isEqualTo("CHEM-HCL-37");
    }

    @Test
    @DisplayName("Should return all products in catalog")
    void getAllProducts_success() {
        Product noStock = Product.builder().code("CHEM-NAOH-48").name("Caustic Soda").build();
        noStock.setId(2L);
        when(productRepository.findAll(any(Sort.class))).thenReturn(List.of(product, noStock));
        when(inventoryStockService.getStockLevelsForAllProducts())
                .thenReturn(Map.of(1L, new StockLevel(new BigDecimal("120.00"), new BigDecimal("30.00"))));

        List<ProductResponse> responses = productService.getAllProducts();

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).getCode()).isEqualTo("CHEM-HCL-37");
        assertThat(responses.get(0).getAvailableStock()).isEqualByComparingTo("120.00");
        assertThat(responses.get(0).getTotalStock()).isEqualByComparingTo("150.00");
        // Products without lots fall back to zero stock
        assertThat(responses.get(1).getTotalStock()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Should return only active products for the portal catalog with stock levels")
    void getActiveCatalog_success() {
        when(productRepository.findByIsActiveTrueOrderByIdAsc()).thenReturn(List.of(product));
        when(inventoryStockService.getStockLevelsForAllProducts()).thenReturn(Map.of());

        List<ProductResponse> catalog = productService.getActiveCatalog();

        assertThat(catalog).extracting(ProductResponse::getCode).containsExactly("CHEM-HCL-37");
        assertThat(catalog.get(0).getAvailableStock()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Should add QC released quantity to the product's cumulative safety stock")
    void recordQcReleasedQuantity_addsAndSaves() {
        productService.recordQcReleasedQuantity(product, new BigDecimal("250.00"));

        assertThat(product.getSafetyStockQuantity()).isEqualByComparingTo("750.00");
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Should seed default products when repository is empty")
    void seedDefaultProductsIfEmpty_whenEmpty_savesAllDefaults() {
        when(productRepository.count()).thenReturn(0L);

        productService.seedDefaultProductsIfEmpty();

        verify(productRepository).saveAll(any());
    }
}
