package com.zs.inventory.service;

import java.math.BigDecimal;

/**
 * Physical stock of one product.
 *
 * @param released   quantity in QC-released lots (available for dispatch)
 * @param quarantine quantity in lots awaiting QC
 */
public record StockLevel(BigDecimal released, BigDecimal quarantine) {

    public static final StockLevel EMPTY = new StockLevel(BigDecimal.ZERO, BigDecimal.ZERO);

    public BigDecimal total() {
        return released.add(quarantine);
    }
}
