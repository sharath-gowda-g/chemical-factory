package com.zs.inventory;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.model.MaterialLot;
import com.zs.inventory.repository.MaterialLotRepository;
import com.zs.inventory.repository.MaterialLotRepository.ProductStockRow;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.LotAllocation;
import com.zs.inventory.service.StockLevel;
import com.zs.product.model.Product;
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
class InventoryStockServiceTest {

    @Mock
    private MaterialLotRepository materialLotRepository;

    @InjectMocks
    private InventoryStockService inventoryStockService;

    private Product product;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .build();
        product.setId(1L);
    }

    @Test
    @DisplayName("consumeFifo fully consumes earlier lots and partially reduces the last one")
    void consumeFifo_consumesOldestFirst() {
        MaterialLot first = lot("LOT-1", "300.00");
        MaterialLot second = lot("LOT-2", "200.00");
        MaterialLot third = lot("LOT-3", "400.00");

        List<LotAllocation> allocations = inventoryStockService.consumeFifo(
                List.of(first, second, third), new BigDecimal("650.00"), "SO-1001");

        assertThat(allocations).extracting(LotAllocation::lot).containsExactly(first, second, third);
        assertThat(allocations).extracting(LotAllocation::quantity)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("300.00"), new BigDecimal("200.00"), new BigDecimal("150.00"));

        for (MaterialLot consumed : List.of(first, second)) {
            assertThat(consumed.getQuantity()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(consumed.getStatus()).isEqualTo(LotStatus.CONSUMED);
            assertThat(consumed.getLocation()).isEqualTo("Dispatched / Consumed for SO-1001");
        }

        assertThat(third.getQuantity()).isEqualByComparingTo("250.00");
        assertThat(third.getStatus()).isEqualTo(LotStatus.RELEASED);
        assertThat(third.getLocation()).isEqualTo("Main Chemical Warehouse Bay-1");

        verify(materialLotRepository).save(first);
        verify(materialLotRepository).save(second);
        verify(materialLotRepository).save(third);
    }

    @Test
    @DisplayName("getStockLevelsForAllProducts aggregates RELEASED vs QUARANTINE rows per product")
    void getStockLevelsForAllProducts_aggregatesPerProductAndStatus() {
        when(materialLotRepository.sumQuantityByProductAndStatus(any())).thenReturn(List.of(
                row(1L, LotStatus.RELEASED, "300.00"),
                row(1L, LotStatus.QUARANTINE, "120.00"),
                row(2L, LotStatus.QUARANTINE, "50.00")));

        Map<Long, StockLevel> levels = inventoryStockService.getStockLevelsForAllProducts();

        assertThat(levels).containsOnlyKeys(1L, 2L);
        assertThat(levels.get(1L).released()).isEqualByComparingTo("300.00");
        assertThat(levels.get(1L).quarantine()).isEqualByComparingTo("120.00");
        assertThat(levels.get(1L).total()).isEqualByComparingTo("420.00");
        assertThat(levels.get(2L).released()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(levels.get(2L).quarantine()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("getStockLevel returns EMPTY for a product without stock")
    void getStockLevel_noRows_returnsEmpty() {
        when(materialLotRepository.sumQuantityByStatusForProduct(any(), any())).thenReturn(List.of());

        assertThat(inventoryStockService.getStockLevel(9L)).isEqualTo(StockLevel.EMPTY);
    }

    @Test
    @DisplayName("getLotForUpdate throws ResourceNotFoundException when the lot does not exist")
    void getLotForUpdate_absent_throwsNotFound() {
        when(materialLotRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryStockService.getLotForUpdate(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("MaterialLot");
    }

    @Test
    @DisplayName("QC release moves the lot to RELEASED in the main warehouse; QC rejection to the hazmat vault")
    void releaseAndRejectAfterQc_updateStatusAndLocation() {
        MaterialLot passed = lot("LOT-P", "800.00");
        passed.setStatus(LotStatus.QUARANTINE);
        MaterialLot failed = lot("LOT-F", "800.00");
        failed.setStatus(LotStatus.QUARANTINE);

        inventoryStockService.releaseAfterQc(passed);
        inventoryStockService.rejectAfterQc(failed);

        assertThat(passed.getStatus()).isEqualTo(LotStatus.RELEASED);
        assertThat(passed.getLocation()).isEqualTo("Main Chemical Warehouse Bay-1");
        assertThat(failed.getStatus()).isEqualTo(LotStatus.REJECTED);
        assertThat(failed.getLocation()).isEqualTo("Hazmat Quarantine Rejection Vault");
        verify(materialLotRepository).save(passed);
        verify(materialLotRepository).save(failed);
    }

    private MaterialLot lot(String lotNumber, String quantity) {
        return MaterialLot.builder()
                .lotNumber(lotNumber)
                .product(product)
                .quantity(new BigDecimal(quantity))
                .unit(UnitOfMeasure.LITER)
                .status(LotStatus.RELEASED)
                .location("Main Chemical Warehouse Bay-1")
                .build();
    }

    private static ProductStockRow row(Long productId, LotStatus status, String quantity) {
        return new ProductStockRow() {
            @Override
            public Long getProductId() {
                return productId;
            }

            @Override
            public LotStatus getStatus() {
                return status;
            }

            @Override
            public BigDecimal getQuantity() {
                return new BigDecimal(quantity);
            }
        };
    }
}
