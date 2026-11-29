package com.zs.inventory.service;

import com.zs.inventory.model.MaterialLot;

import java.math.BigDecimal;

/**
 * A quantity taken from a specific lot when fulfilling demand.
 *
 * @param lot      the lot consumed from
 * @param quantity quantity taken from that lot
 */
public record LotAllocation(MaterialLot lot, BigDecimal quantity) {
}
