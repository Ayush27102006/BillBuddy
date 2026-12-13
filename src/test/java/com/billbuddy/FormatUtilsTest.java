package com.billbuddy;

import com.billbuddy.util.FormatUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for the formatting helpers shared by the console and the website.
 *
 * <p>These tests are deliberately independent of MySQL, so they run on any
 * machine with a JDK. Database behaviour is covered by the manual test report.</p>
 */
class FormatUtilsTest {

    @Test
    @DisplayName("Indian digit grouping: 1,25,000.00")
    void formatsIndianGrouping() {
        assertEquals("₹1,25,000.00", FormatUtils.currency(new BigDecimal("125000")));
    }

    @Test
    @DisplayName("Small amounts keep two decimals")
    void formatsSmallAmounts() {
        assertEquals("₹999.50", FormatUtils.currency(new BigDecimal("999.5")));
    }

    @Test
    @DisplayName("Null money is treated as zero")
    void formatsNullAsZero() {
        assertEquals("₹0.00", FormatUtils.currency(null));
    }

    @Test
    @DisplayName("Negative amounts keep the Indian grouping")
    void formatsNegativeAmounts() {
        assertEquals("₹-12,34,567.89", FormatUtils.currency(new BigDecimal("-1234567.89")));
    }

    @Test
    @DisplayName("Plain numbers omit the currency symbol")
    void formatsNumberWithoutSymbol() {
        assertEquals("1,25,000.00", FormatUtils.number(new BigDecimal("125000")));
    }

    @Test
    @DisplayName("Percent change is rounded to one decimal")
    void computesPercentChange() {
        assertEquals(25.0, FormatUtils.percentChange(new BigDecimal("100"), new BigDecimal("125")));
        assertEquals(-50.0, FormatUtils.percentChange(new BigDecimal("100"), new BigDecimal("50")));
        assertEquals(100.0, FormatUtils.percentChange(BigDecimal.ZERO, new BigDecimal("10")));
        assertEquals(0.0, FormatUtils.percentChange(BigDecimal.ZERO, BigDecimal.ZERO));
    }

    @Test
    @DisplayName("ISO dates become Indian display dates")
    void formatsPrettyDate() {
        assertEquals("13 Dec 2026", FormatUtils.prettyDate("2026-12-13"));
    }

    @Test
    @DisplayName("Invalid dates pass through unchanged instead of throwing")
    void handlesInvalidDate() {
        assertEquals("not-a-date", FormatUtils.prettyDate("not-a-date"));
        assertEquals("", FormatUtils.prettyDate(null));
    }

    @Test
    @DisplayName("CSV cells are escaped only when required")
    void escapesCsv() {
        assertEquals("plain", FormatUtils.csv("plain"));
        assertEquals("\"a,b\"", FormatUtils.csv("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", FormatUtils.csv("say \"hi\""));
        assertEquals("", FormatUtils.csv(null));
    }
}
