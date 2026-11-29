package com.zs.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Cancels an order; the reason is stored on the order and in the audit trail. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CancelRequest {

    @NotBlank(message = "A cancellation reason is required")
    @Size(max = 500, message = "Reason must be at most 500 characters")
    private String reason;
}
