package com.zs.inventory.service;

import com.zs.inventory.model.MaterialLot;

import java.util.List;

/**
 * Read-only snapshot of one product's lots that can fulfil demand, each list oldest first.
 *
 * @param released   QC-released lots
 * @param quarantine lots awaiting QC
 */
public record FifoLots(List<MaterialLot> released, List<MaterialLot> quarantine) {

    public static final FifoLots EMPTY = new FifoLots(List.of(), List.of());
}
