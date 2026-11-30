package com.zs.billing;

import com.zs.billing.service.GstCalculator;
import com.zs.common.enums.SupplyType;
import com.zs.common.money.AmountInWords;
import com.zs.common.tax.GstStates;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class GstCalculatorTest {

    @Test
    @DisplayName("Same state (Karnataka 29 -> 29): CGST + SGST at half the rate each")
    void intraState() {
        assertThat(GstCalculator.supplyType("29", "29")).isEqualTo(SupplyType.INTRA_STATE);
        GstCalculator.LineTax tax = GstCalculator.lineTax(new BigDecimal("10000.00"), new BigDecimal("18"), SupplyType.INTRA_STATE);
        assertThat(tax.cgst()).isEqualByComparingTo("900.00");
        assertThat(tax.sgst()).isEqualByComparingTo("900.00");
        assertThat(tax.igst()).isEqualByComparingTo("0");
        assertThat(tax.lineTotal()).isEqualByComparingTo("11800.00");
    }

    @Test
    @DisplayName("Another state (29 -> 27 Maharashtra): IGST at the full rate")
    void interState() {
        assertThat(GstCalculator.supplyType("29", "27")).isEqualTo(SupplyType.INTER_STATE);
        GstCalculator.LineTax tax = GstCalculator.lineTax(new BigDecimal("10000.00"), new BigDecimal("18"), SupplyType.INTER_STATE);
        assertThat(tax.igst()).isEqualByComparingTo("1800.00");
        assertThat(tax.cgst().add(tax.sgst())).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Each half is rounded to the paisa; the total is rounded to the rupee with the round-off shown")
    void rounding() {
        GstCalculator.LineTax tax = GstCalculator.lineTax(new BigDecimal("333.33"), new BigDecimal("18"), SupplyType.INTRA_STATE);
        assertThat(tax.cgst()).isEqualByComparingTo("30.00");   // 29.99997 -> 30.00
        assertThat(tax.lineTotal()).isEqualByComparingTo("393.33");
        GstCalculator.Rounded rounded = GstCalculator.roundToRupee(tax.lineTotal());
        assertThat(rounded.grandTotal()).isEqualByComparingTo("393");
        assertThat(rounded.roundOff()).isEqualByComparingTo("-0.33");
        assertThat(GstCalculator.roundToRupee(new BigDecimal("100.50")).roundOff()).isEqualByComparingTo("0.50");
    }

    @Test
    @DisplayName("Amounts in words use lakh and crore")
    void amountInWords() {
        assertThat(AmountInWords.rupees(new BigDecimal("123456.70")))
                .isEqualTo("Rupees One Lakh Twenty Three Thousand Four Hundred Fifty Six and Seventy Paise Only");
        assertThat(AmountInWords.rupees(new BigDecimal("12000000"))).isEqualTo("Rupees One Crore Twenty Lakh Only");
        assertThat(AmountInWords.rupees(new BigDecimal("11800"))).isEqualTo("Rupees Eleven Thousand Eight Hundred Only");
        assertThat(AmountInWords.rupees(BigDecimal.ZERO)).isEqualTo("Rupees Zero Only");
    }

    @Test
    @DisplayName("GST state codes come from the first two digits of a valid GSTIN")
    void stateCodes() {
        assertThat(GstStates.stateCodeOfGstin("29ABCDE1234F1Z5")).isEqualTo("29");
        assertThat(GstStates.nameOf("29")).isEqualTo("Karnataka");
        assertThat(GstStates.stateCodeOfGstin("99XYZ")).isNull();
        assertThat(GstStates.stateCodeOfGstin(null)).isNull();
    }
}
