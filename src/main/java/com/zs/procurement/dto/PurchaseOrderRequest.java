package com.zs.procurement.dto;

import java.util.List;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.Valid;
import com.zs.common.dto.OrderLines;
import com.zs.common.dto.OrderLineRequest;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zs.common.enums.UnitOfMeasure;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchaseOrderRequest {

    private String poNumber;

    @NotNull(message = "Supplier ID is required")
    private Long supplierId;

    /** Legacy single-product form; use {@link #lines} for new clients. */
    private Long productId;

    @Positive(message = "Ordered quantity must be greater than zero")
    private BigDecimal orderedQuantity;

    private UnitOfMeasure unit;

    @Positive(message = "Unit price must be greater than zero")
    private BigDecimal unitPrice;

    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;

    private String notes;

    /** One line per chemical; each chemical at most once. */
    @Valid
    private List<OrderLineRequest> lines;

    @JsonIgnore
    @AssertTrue(message = "Provide either 'lines' or productId/orderedQuantity/unitPrice")
    public boolean isLinesOrSingleProduct() {
        return OrderLines.isValidForm(lines, productId, orderedQuantity, unitPrice);
    }

    @JsonIgnore
    @AssertTrue(message = "Each chemical may appear only once per order")
    public boolean isDistinctProducts() {
        return OrderLines.hasDistinctProducts(lines);
    }

    /** The order's lines, whichever request form was used. */
    @JsonIgnore
    public List<OrderLineRequest> normalizedLines() {
        return OrderLines.normalize(lines, productId, orderedQuantity, unitPrice, unit);
    }
}
