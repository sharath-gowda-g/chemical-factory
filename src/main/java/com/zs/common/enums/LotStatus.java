package com.zs.common.enums;

public enum LotStatus {
    QUARANTINE,
    RELEASED,
    REJECTED,
    CONSUMED,
    /** Past its expiry date: never dispatched; awaiting disposal. */
    EXPIRED
}
