package com.billbuddy.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Formatting helpers shared by the API and the console.
 *
 * <p>Money is rendered with the Indian digit grouping (₹1,25,000.00). The
 * grouping is applied explicitly because a plain {@link java.text.DecimalFormat}
 * pattern such as {@code #,##,##0.00} groups in threes on many JDKs.</p>
 */
public final class FormatUtils {

    public static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

    private FormatUtils() {
    }

    /** Indian-format currency string, e.g. {@code ₹1,25,000.00}. */
    public static String currency(BigDecimal amount) {
        return "₹" + number(amount);
    }

    /**
     * Indian-format number without the currency symbol.
     *
     * <p>Digits are grouped as three at the end and then two at a time:
     * 1,25,000.00 · 12,34,567.89 · 1,00,00,000.00.</p>
     */
    public static String number(BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount;
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;

        String plain = scaled.abs().toPlainString();
        int dot = plain.indexOf('.');
        String integerPart = plain.substring(0, dot);
        String decimals = plain.substring(dot + 1);

        if (integerPart.length() > 3) {
            String lastThree = integerPart.substring(integerPart.length() - 3);
            String rest = integerPart.substring(0, integerPart.length() - 3);
            StringBuilder grouped = new StringBuilder();
            int index = 0;
            // The first group is one digit when the remaining length is odd.
            if (rest.length() % 2 == 1) {
                grouped.append(rest.charAt(index++));
                if (index < rest.length()) {
                    grouped.append(',');
                }
            }
            while (index < rest.length()) {
                grouped.append(rest, index, index + 2);
                index += 2;
                if (index < rest.length()) {
                    grouped.append(',');
                }
            }
            integerPart = grouped + "," + lastThree;
        }

        return (negative ? "-" : "") + integerPart + "." + decimals;
    }

    /** "13 Dec 2026" style date for display. */
    public static String prettyDate(String isoDate) {
        if (isoDate == null || isoDate.isBlank()) {
            return "";
        }
        try {
            return LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("dd MMM yyyy"));
        } catch (RuntimeException e) {
            return isoDate;
        }
    }

    /** Percentage change from {@code previous} to {@code current}; 0 when previous is zero. */
    public static double percentChange(BigDecimal previous, BigDecimal current) {
        if (previous == null || current == null) {
            return 0;
        }
        if (previous.compareTo(BigDecimal.ZERO) == 0) {
            return current.compareTo(BigDecimal.ZERO) == 0 ? 0 : 100;
        }
        BigDecimal change = current.subtract(previous)
                .divide(previous, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
        return change.setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    /** Escapes a value for safe inclusion in a CSV cell. */
    public static String csv(String value) {
        if (value == null) {
            return "";
        }
        String escaped = value.replace("\"", "\"\"");
        if (escaped.contains(",") || escaped.contains("\"") || escaped.contains("\n")) {
            return "\"" + escaped + "\"";
        }
        return escaped;
    }
}
