package com.zs.billing.service;

import com.zs.common.enums.SupplyType;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * GST on one invoice line. Pure arithmetic, no I/O, so the tax rules can be tested in isolation.
 * <ul>
 *   <li>Intra-state: CGST and SGST, each at half the rate, each rounded to the paisa.</li>
 *   <li>Inter-state: IGST at the full rate.</li>
 * </ul>
 */
public final class GstCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TWO_HUNDRED = new BigDecimal("200");

    private GstCalculator() {
    }

    /** Tax on one line. */
    public record LineTax(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {

        public BigDecimal totalTax() {
            return cgst.add(sgst).add(igst);
        }

        public BigDecimal lineTotal() {
            return taxable.add(totalTax());
        }
    }

    /** Invoice total rounded to the rupee, with the round-off shown separately. */
    public record Rounded(BigDecimal grandTotal, BigDecimal roundOff) {
    }

    public static SupplyType supplyType(String sellerStateCode, String placeOfSupply) {
        return sellerStateCode.equals(placeOfSupply) ? SupplyType.INTRA_STATE : SupplyType.INTER_STATE;
    }

    public static LineTax lineTax(BigDecimal taxableValue, BigDecimal ratePercent, SupplyType type) {
        BigDecimal taxable = taxableValue.setScale(2, RoundingMode.HALF_UP);
        if (type == SupplyType.INTRA_STATE) {
            BigDecimal half = taxable.multiply(ratePercent).divide(TWO_HUNDRED, 2, RoundingMode.HALF_UP);
            return new LineTax(taxable, half, half, zero());
        }
        BigDecimal igst = taxable.multiply(ratePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return new LineTax(taxable, zero(), zero(), igst);
    }

    public static Rounded roundToRupee(BigDecimal exactTotal) {
        BigDecimal grand = exactTotal.setScale(0, RoundingMode.HALF_UP).setScale(2);
        return new Rounded(grand, grand.subtract(exactTotal.setScale(2, RoundingMode.HALF_UP)));
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }
}
