package com.zs.common.tax;

import com.zs.common.exception.InvalidRequestException;

import java.math.BigDecimal;
import java.util.List;

/** The GST rate slabs a product may carry. */
public final class GstRates {

    public static final BigDecimal DEFAULT = new BigDecimal("18.00");

    private static final List<BigDecimal> SLABS = List.of("0", "0.25", "3", "5", "12", "18", "28").stream()
            .map(BigDecimal::new).toList();

    private GstRates() {
    }

    /** @throws InvalidRequestException if the rate is not a GST slab */
    public static BigDecimal require(BigDecimal rate) {
        if (rate == null || SLABS.stream().noneMatch(s -> s.compareTo(rate) == 0)) {
            throw new InvalidRequestException("GST rate must be one of 0, 0.25, 3, 5, 12, 18 or 28 percent.");
        }
        return rate.setScale(2);
    }
}
