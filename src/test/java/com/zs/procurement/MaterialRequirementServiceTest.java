package com.zs.procurement;

import org.springframework.data.domain.Sort;
import com.zs.common.enums.RequirementStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.inventory.service.InventoryStockService;
import com.zs.inventory.service.StockLevel;
import com.zs.procurement.dto.MaterialRequirementResponse;
import com.zs.procurement.model.MaterialRequirement;
import com.zs.procurement.repository.MaterialRequirementRepository;
import com.zs.procurement.service.MaterialRequirementService;
import com.zs.product.model.Product;
import com.zs.sales.event.SalesOrderDeliveredEvent;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MaterialRequirementServiceTest {

    @Mock
    private MaterialRequirementRepository materialRequirementRepository;
    @Mock
    private SalesOrderService salesOrderService;
    @Mock
    private InventoryStockService inventoryStockService;

    @InjectMocks
    private MaterialRequirementService materialRequirementService;

    private Product product;
    private SalesOrder salesOrder;
    private MaterialRequirement requirement;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .safetyStockQuantity(new BigDecimal("200.00")) // 200L available in stock
                .build();
        product.setId(1L);

        salesOrder = SalesOrder.builder()
                .orderNumber("SO-1001")
                .build();
        salesOrder.setId(10L);
        salesOrder.addLine(SalesOrderLine.builder()
                .product(product)
                .orderedQuantity(new BigDecimal("1000.00")) // 1000L ordered -> Shortage = 800L
                .unit(UnitOfMeasure.LITER)
                .build());

        requirement = MaterialRequirement.builder()
                .requirementNumber("MR-SO-1001")
                .product(product)
                .salesOrder(salesOrder)
                .requiredQuantity(new BigDecimal("1000.00"))
                .currentStockQuantity(new BigDecimal("200.00"))
                .shortageQuantity(new BigDecimal("800.00"))
                .unit(UnitOfMeasure.LITER)
                .status(RequirementStatus.PURCHASE_REQUISITION_RAISED)
                .build();
        requirement.setId(100L);
    }

    @Test
    @DisplayName("Should detect shortage and auto-raise purchase requisition when stock is insufficient")
    void calculateAndGetRequirements_withShortage() {
        when(salesOrderService.getSalesOrderEntity(10L)).thenReturn(salesOrder);
        when(inventoryStockService.getStockLevel(1L))
                .thenReturn(new StockLevel(new BigDecimal("200.00"), BigDecimal.ZERO));
        when(materialRequirementRepository.findBySalesOrderIdAndProductId(10L, 1L)).thenReturn(Optional.empty());
        when(materialRequirementRepository.save(any(MaterialRequirement.class))).thenReturn(requirement);

        List<MaterialRequirementResponse> responses = materialRequirementService.calculateAndGetRequirementsBySalesOrder(10L);

        assertThat(responses).hasSize(1);
        MaterialRequirementResponse res = responses.get(0);
        assertThat(res.getRequirementNumber()).isEqualTo("MR-SO-1001");
        assertThat(res.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(res.getRequiredQuantity()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(res.getCurrentStockQuantity()).isEqualTo(new BigDecimal("200.00"));
        assertThat(res.getShortageQuantity()).isEqualTo(new BigDecimal("800.00"));
        assertThat(res.getStatus()).isEqualTo(RequirementStatus.PURCHASE_REQUISITION_RAISED);
        verify(materialRequirementRepository).save(any(MaterialRequirement.class));
    }

    @Test
    @DisplayName("Should allocate stock when available stock is sufficient (zero shortage)")
    void calculateAndGetRequirements_sufficientStock_noShortage() {
        MaterialRequirement noShortageReq = MaterialRequirement.builder()
                .requirementNumber("MR-SO-1001")
                .product(product)
                .salesOrder(salesOrder)
                .requiredQuantity(new BigDecimal("1000.00"))
                .currentStockQuantity(new BigDecimal("1500.00"))
                .shortageQuantity(BigDecimal.ZERO)
                .unit(UnitOfMeasure.LITER)
                .status(RequirementStatus.STOCK_ALLOCATED)
                .build();

        when(salesOrderService.getSalesOrderEntity(10L)).thenReturn(salesOrder);
        when(inventoryStockService.getStockLevel(1L))
                .thenReturn(new StockLevel(new BigDecimal("1500.00"), BigDecimal.ZERO));
        when(materialRequirementRepository.findBySalesOrderIdAndProductId(10L, 1L)).thenReturn(Optional.empty());
        when(materialRequirementRepository.save(any(MaterialRequirement.class))).thenReturn(noShortageReq);

        List<MaterialRequirementResponse> responses = materialRequirementService.calculateAndGetRequirementsBySalesOrder(10L);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getShortageQuantity()).isEqualTo(BigDecimal.ZERO);
        assertThat(responses.get(0).getStatus()).isEqualTo(RequirementStatus.STOCK_ALLOCATED);
    }

    @Test
    @DisplayName("Should raise one requirement per order line, numbering later lines with an -L<n> suffix")
    void calculateAndGetRequirements_twoLines_oneRequirementPerLine() {
        Product naoh = Product.builder().code("CHEM-NAOH-50").unitOfMeasure(UnitOfMeasure.KG).build();
        naoh.setId(2L);
        salesOrder.addLine(SalesOrderLine.builder()
                .product(naoh)
                .orderedQuantity(new BigDecimal("50.00"))
                .unit(UnitOfMeasure.KG)
                .build());

        when(salesOrderService.getSalesOrderEntity(10L)).thenReturn(salesOrder);
        when(inventoryStockService.getStockLevel(1L))
                .thenReturn(new StockLevel(new BigDecimal("200.00"), BigDecimal.ZERO));
        when(inventoryStockService.getStockLevel(2L))
                .thenReturn(new StockLevel(new BigDecimal("80.00"), BigDecimal.ZERO));
        when(materialRequirementRepository.findBySalesOrderIdAndProductId(eq(10L), any())).thenReturn(Optional.empty());
        when(materialRequirementRepository.save(any(MaterialRequirement.class))).thenAnswer(inv -> inv.getArgument(0));

        List<MaterialRequirementResponse> responses = materialRequirementService.calculateAndGetRequirementsBySalesOrder(10L);

        assertThat(responses).extracting(MaterialRequirementResponse::getRequirementNumber)
                .containsExactly("MR-SO-1001", "MR-SO-1001-L2");
        assertThat(responses).extracting(MaterialRequirementResponse::getProductCode)
                .containsExactly("CHEM-HCL-37", "CHEM-NAOH-50");
        assertThat(responses.get(0).getShortageQuantity()).isEqualByComparingTo("800.00");
        assertThat(responses.get(0).getStatus()).isEqualTo(RequirementStatus.PURCHASE_REQUISITION_RAISED);
        assertThat(responses.get(1).getShortageQuantity()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(responses.get(1).getStatus()).isEqualTo(RequirementStatus.STOCK_ALLOCATED);
    }

    @Test
    @DisplayName("Should note the sourcing outcome on every requirement of the order")
    void recordSourcingOutcome_notesEveryRequirement() {
        MaterialRequirement second = MaterialRequirement.builder()
                .requirementNumber("MR-SO-1001-L2")
                .product(product)
                .salesOrder(salesOrder)
                .build();
        when(salesOrderService.getSalesOrderEntity(10L)).thenReturn(salesOrder);
        when(inventoryStockService.getStockLevel(1L))
                .thenReturn(new StockLevel(new BigDecimal("200.00"), BigDecimal.ZERO));
        when(materialRequirementRepository.findBySalesOrderIdAndProductId(10L, 1L)).thenReturn(Optional.of(requirement));
        when(materialRequirementRepository.save(any(MaterialRequirement.class))).thenAnswer(inv -> inv.getArgument(0));
        when(materialRequirementRepository.findBySalesOrderId(10L)).thenReturn(List.of(requirement, second));

        materialRequirementService.recordSourcingOutcome(10L, "PO-1 placed | CHEM-NAOH-50 uncovered");

        assertThat(requirement.getNotes()).isEqualTo("PO-1 placed | CHEM-NAOH-50 uncovered");
        assertThat(second.getNotes()).isEqualTo("PO-1 placed | CHEM-NAOH-50 uncovered");
        verify(materialRequirementRepository).save(second);
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when sales order is invalid")
    void calculateAndGetRequirements_invalidSalesOrderId_throwsException() {
        when(salesOrderService.getSalesOrderEntity(99L))
                .thenThrow(new ResourceNotFoundException("SalesOrder", "id", 99L));

        assertThatThrownBy(() -> materialRequirementService.calculateAndGetRequirementsBySalesOrder(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should list all material requirements")
    void getAllRequirements_success() {
        when(materialRequirementRepository.findAll(any(Sort.class))).thenReturn(List.of(requirement));

        List<MaterialRequirementResponse> responses = materialRequirementService.getAllRequirements();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getRequirementNumber()).isEqualTo("MR-SO-1001");
    }

    @Test
    @DisplayName("Should close the order's requirements (zero shortage, STOCK_ALLOCATED) when the order is delivered")
    void onSalesOrderDelivered_closesRequirements() {
        when(materialRequirementRepository.findBySalesOrderId(10L)).thenReturn(List.of(requirement));

        materialRequirementService.onSalesOrderDelivered(new SalesOrderDeliveredEvent(10L, "SO-1001"));

        assertThat(requirement.getShortageQuantity()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(requirement.getStatus()).isEqualTo(RequirementStatus.STOCK_ALLOCATED);
        verify(materialRequirementRepository).save(requirement);
    }
}
