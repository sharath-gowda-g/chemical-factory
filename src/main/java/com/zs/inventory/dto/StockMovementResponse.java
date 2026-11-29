package com.zs.inventory.dto;

import com.zs.inventory.model.StockMovement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One entry of a lot's stock ledger. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementResponse {

    private Long id;
    private LocalDateTime occurredAt;
    private StockMovement.Type movementType;
    private BigDecimal quantity;
    private BigDecimal balanceAfter;
    private String referenceType;
    private Long referenceId;
    private String actorEmail;
    private String note;

    public static StockMovementResponse from(StockMovement m) {
        return StockMovementResponse.builder()
                .id(m.getId())
                .occurredAt(m.getOccurredAt())
                .movementType(m.getMovementType())
                .quantity(m.getQuantity())
                .balanceAfter(m.getBalanceAfter())
                .referenceType(m.getReferenceType())
                .referenceId(m.getReferenceId())
                .actorEmail(m.getActorEmail())
                .note(m.getNote())
                .build();
    }
}
