package com.zs.common.tax;

import com.zs.common.exception.InvalidRequestException;

import java.util.Map;

/** Indian GST state codes (the first two digits of every GSTIN). */
public final class GstStates {

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("01", "Jammu and Kashmir"), Map.entry("02", "Himachal Pradesh"), Map.entry("03", "Punjab"),
            Map.entry("04", "Chandigarh"), Map.entry("05", "Uttarakhand"), Map.entry("06", "Haryana"),
            Map.entry("07", "Delhi"), Map.entry("08", "Rajasthan"), Map.entry("09", "Uttar Pradesh"),
            Map.entry("10", "Bihar"), Map.entry("11", "Sikkim"), Map.entry("12", "Arunachal Pradesh"),
            Map.entry("13", "Nagaland"), Map.entry("14", "Manipur"), Map.entry("15", "Mizoram"),
            Map.entry("16", "Tripura"), Map.entry("17", "Meghalaya"), Map.entry("18", "Assam"),
            Map.entry("19", "West Bengal"), Map.entry("20", "Jharkhand"), Map.entry("21", "Odisha"),
            Map.entry("22", "Chhattisgarh"), Map.entry("23", "Madhya Pradesh"), Map.entry("24", "Gujarat"),
            Map.entry("26", "Dadra and Nagar Haveli and Daman and Diu"), Map.entry("27", "Maharashtra"),
            Map.entry("29", "Karnataka"), Map.entry("30", "Goa"), Map.entry("31", "Lakshadweep"),
            Map.entry("32", "Kerala"), Map.entry("33", "Tamil Nadu"), Map.entry("34", "Puducherry"),
            Map.entry("35", "Andaman and Nicobar Islands"), Map.entry("36", "Telangana"),
            Map.entry("37", "Andhra Pradesh"), Map.entry("38", "Ladakh"));

    private GstStates() {
    }

    public static boolean isValid(String code) {
        return code != null && NAMES.containsKey(code);
    }

    /** State name for a code, or null if unknown. */
    public static String nameOf(String code) {
        return code == null ? null : NAMES.get(code);
    }

    /** The state code of a GSTIN (its first two digits), or null if it does not start with a valid one. */
    public static String stateCodeOfGstin(String gstin) {
        if (gstin == null || gstin.length() < 2) {
            return null;
        }
        String code = gstin.trim().substring(0, 2);
        return isValid(code) ? code : null;
    }

    /**
     * Validates an optional state code.
     *
     * @return the code, or null when blank
     * @throws InvalidRequestException if it is not a GST state code
     */
    public static String require(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String trimmed = code.trim();
        if (!isValid(trimmed)) {
            throw new InvalidRequestException("Unknown GST state code " + trimmed + ".");
        }
        return trimmed;
    }
}
