package com.zs.procurement.dto;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.procurement.service.SourcingPlanner;
import com.zs.product.model.Product;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * How a quantity of a chemical would be sourced from the supplier catalog (preview, nothing placed).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourcingPlanResponse {

    private Long productId;
    private String productCode;
    private UnitOfMeasure unit;
    private BigDecimal requestedQuantity;
    private BigDecimal coveredQuantity;
    private BigDecimal uncoveredQuantity;
    private BigDecimal totalAmount;
    private List<Line> lines;

    /** One supplier's share of the plan, in sourcing order. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Line {
        private Long supplierId;
        private String supplierCode;
        private String supplierName;
        private BigDecimal distanceKm;
        private BigDecimal unitPrice;
        private BigDecimal maxSupplyQuantity;
        private BigDecimal quantity;
        private BigDecimal amount;
    }

    public static SourcingPlanResponse from(Product product, SourcingPlanner.Plan plan) {
        List<Line> lines = plan.allocations().stream()
                .map(a -> Line.builder()
                        .supplierId(a.offer().getSupplier().getId())
                        .supplierCode(a.offer().getSupplier().getSupplierCode())
                        .supplierName(a.offer().getSupplier().getName())
                        .distanceKm(a.offer().getSupplier().getDistanceKm())
                        .unitPrice(a.offer().getUnitPrice())
                        .maxSupplyQuantity(a.offer().getMaxSupplyQuantity())
                        .quantity(a.quantity())
                        .amount(a.amount())
                        .build())
                .toList();
        return SourcingPlanResponse.builder()
                .productId(product.getId())
                .productCode(product.getCode())
                .unit(product.getUnitOfMeasure())
                .requestedQuantity(plan.shortage())
                .coveredQuantity(plan.coveredQuantity())
                .uncoveredQuantity(plan.uncovered())
                .totalAmount(lines.stream().map(Line::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .lines(lines)
                .build();
    }
}
