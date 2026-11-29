package com.zs.inventory.dto;

import jakarta.validation.constraints.FutureOrPresent;
import java.math.BigDecimal;
import java.time.LocalDate;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.AssertTrue;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReceiveLotRequest {

    @NotNull(message = "Purchase Order ID is required")
    private Long purchaseOrderId;

    /** Required when the purchase order has more than one line. */
    private Long purchaseOrderLineId;

    /**
     * Quantity delivered now. Optional: defaults to everything still outstanding on the line. A
     * smaller quantity is a partial delivery; the rest stays on order.
     */
    @Positive(message = "Received quantity must be positive")
    private BigDecimal quantity;

    /** Manufacturer's batch date, from the supplier's certificate (optional). */
    @PastOrPresent(message = "Manufacturing date cannot be in the future")
    private LocalDate manufacturingDate;

    /** End of shelf life (optional); expired goods cannot be received. */
    @FutureOrPresent(message = "Expiry date is in the past; expired goods cannot be received")
    private LocalDate expiryDate;

    @JsonIgnore
    @AssertTrue(message = "Expiry date must be after the manufacturing date")
    public boolean isExpiryAfterManufacturing() {
        return manufacturingDate == null || expiryDate == null || expiryDate.isAfter(manufacturingDate);
    }
}
