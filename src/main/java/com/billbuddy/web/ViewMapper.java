package com.billbuddy.web;

import com.billbuddy.util.FormatUtils;

import java.math.BigDecimal;

/**
 * Small mapping helpers shared by the controllers.
 *
 * <p>Controllers return {@link java.util.Map}s rather than exposing the model
 * objects directly. That keeps the JSON contract stable (a model refactor cannot
 * silently break the UI) and lets us add the pre-formatted Indian currency
 * strings the frontend displays.</p>
 */
public final class ViewMapper {

    private ViewMapper() {
    }

    /** Money as a JSON-safe string with two decimals. */
    public static String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** Money formatted for display: ₹1,25,000.00. */
    public static String display(BigDecimal value) {
        return FormatUtils.currency(value);
    }

    public static String iso(Object value) {
        return value == null ? null : value.toString();
    }
}
