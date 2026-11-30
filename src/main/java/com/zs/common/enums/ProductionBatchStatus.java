package com.zs.common.enums;

/**
 * Life cycle of a production batch:
 * PLANNED -> IN_PROGRESS (raw materials issued) -> COMPLETED (output lot made) or FAILED (nothing usable);
 * PLANNED -> CANCELLED.
 */
public enum ProductionBatchStatus {
    PLANNED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED
}
