package com.zs.procurement.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The supplier has dispatched the goods. Both fields are optional. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShipPurchaseOrderRequest {

    /** Vehicle, consignment or tracking number. */
    @Size(max = 200, message = "Reference must be at most 200 characters")
    private String reference;

    @Size(max = 500, message = "Note must be at most 500 characters")
    private String note;
}
