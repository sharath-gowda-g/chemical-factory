package com.zs.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Writes a rupee amount in words, Indian style (lakh, crore), as printed on GST invoices:
 * {@code 123456.70 -> "Rupees One Lakh Twenty Three Thousand Four Hundred Fifty Six and Seventy Paise Only"}.
 */
public final class AmountInWords {

    private static final String[] ONES = {"", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"};
    private static final String[] TENS = {"", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"};

    private AmountInWords() {
    }

    public static String rupees(BigDecimal amount) {
        BigDecimal value = amount.setScale(2, RoundingMode.HALF_UP).abs();
        long rupees = value.longValue();
        int paise = value.remainder(BigDecimal.ONE).movePointRight(2).intValue();
        StringBuilder sb = new StringBuilder("Rupees ").append(rupees == 0 ? "Zero" : words(rupees));
        if (paise > 0) {
            sb.append(" and ").append(belowHundred(paise)).append(" Paise");
        }
        return sb.append(" Only").toString();
    }

    private static String words(long n) {
        StringBuilder sb = new StringBuilder();
        long crore = n / 10_000_000;
        n %= 10_000_000;
        if (crore > 0) {
            sb.append(words(crore)).append(" Crore ");
        }
        append(sb, n / 100_000, "Lakh");
        n %= 100_000;
        append(sb, n / 1_000, "Thousand");
        n %= 1_000;
        append(sb, n / 100, "Hundred");
        n %= 100;
        if (n > 0) {
            sb.append(belowHundred((int) n));
        }
        return sb.toString().trim();
    }

    private static void append(StringBuilder sb, long count, String unit) {
        if (count > 0) {
            sb.append(belowHundred((int) count)).append(' ').append(unit).append(' ');
        }
    }

    private static String belowHundred(int n) {
        if (n < 20) {
            return ONES[n];
        }
        return (TENS[n / 10] + (n % 10 > 0 ? " " + ONES[n % 10] : "")).trim();
    }
}
