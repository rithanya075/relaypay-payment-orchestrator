package com.relaypay.util;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;

/**
 * Centralized currency and locale utilities for RelayPay India (INR / en-IN).
 * Monetary fields named *Cents represent minor currency units (paise for INR, where 100 paise = ₹1.00)
 * to preserve wire compatibility with existing API schemas.
 */
public final class CurrencyUtils {
    public static final String DEFAULT_CURRENCY = "INR";
    public static final Locale DEFAULT_LOCALE = Locale.forLanguageTag("en-IN");

    private CurrencyUtils() {}

    /**
     * Normalizes an ISO 4217 currency code to uppercase, defaulting to INR when null or blank.
     * Rejects malformed or unknown currency codes with IllegalArgumentException.
     */
    public static String validateAndNormalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return DEFAULT_CURRENCY;
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z]{3}$")) {
            throw new IllegalArgumentException(
                    "Invalid currency '" + currency + "'. Expected a 3-letter ISO 4217 code (default: INR).");
        }
        try {
            Currency.getInstance(normalized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Unsupported ISO 4217 currency code '" + normalized + "' (default: INR).");
        }
        return normalized;
    }

    /**
     * Formats an amount in minor units (paise for INR) using the en-IN locale.
     * For INR, explicitly enforces Indian numbering system grouping (e.g. ₹1,23,456.50)
     * to avoid JDK CLDR grouping differences across Java versions.
     */
    public static String formatMinorUnits(long minorUnits, String currencyCode) {
        String code = (currencyCode == null || currencyCode.isBlank())
                ? DEFAULT_CURRENCY
                : currencyCode.trim().toUpperCase(Locale.ROOT);
        if (DEFAULT_CURRENCY.equals(code)) {
            return formatInr(minorUnits);
        }
        try {
            NumberFormat nf = NumberFormat.getCurrencyInstance(DEFAULT_LOCALE);
            nf.setCurrency(Currency.getInstance(code));
            boolean isWhole = minorUnits % 100 == 0;
            nf.setMinimumFractionDigits(isWhole ? 0 : 2);
            nf.setMaximumFractionDigits(2);
            return nf.format(minorUnits / 100.0);
        } catch (IllegalArgumentException e) {
            return formatInr(minorUnits);
        }
    }

    public static String formatInr(long paise) {
        boolean negative = paise < 0;
        long absPaise = Math.abs(paise);
        long rupees = absPaise / 100;
        long remPaise = absPaise % 100;
        String grouped = formatIndianGrouping(rupees);
        String suffix = remPaise == 0 ? "" : String.format(Locale.ROOT, ".%02d", remPaise);
        return (negative ? "-₹" : "₹") + grouped + suffix;
    }

    private static String formatIndianGrouping(long value) {
        String digits = Long.toString(value);
        int len = digits.length();
        if (len <= 3) {
            return digits;
        }
        String lastThree = digits.substring(len - 3);
        String rest = digits.substring(0, len - 3);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rest.length(); i++) {
            if (i > 0 && (rest.length() - i) % 2 == 0) {
                sb.append(',');
            }
            sb.append(rest.charAt(i));
        }
        sb.append(',').append(lastThree);
        return sb.toString();
    }
}
