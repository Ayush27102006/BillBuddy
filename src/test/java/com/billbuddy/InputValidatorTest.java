package com.billbuddy;

import com.billbuddy.util.InputValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Validation rules used by both the REST controllers and the console menus. */
class InputValidatorTest {

    @Test
    void acceptsValidEmail() {
        assertTrue(InputValidator.isValidEmail("ayush.mahajan@example.com"));
        assertTrue(InputValidator.isValidEmail("a_b+tag@sub.example.co.in"));
    }

    @Test
    void rejectsInvalidEmail() {
        assertFalse(InputValidator.isValidEmail("missing-at.example.com"));
        assertFalse(InputValidator.isValidEmail("no@tld"));
        assertFalse(InputValidator.isValidEmail(null));
        assertFalse(InputValidator.isValidEmail(" "));
    }

    @Test
    void validatesIndianMobileNumbers() {
        assertTrue(InputValidator.isValidPhone("9876543210"));
        assertTrue(InputValidator.isValidPhone("6000000000"));
        assertFalse(InputValidator.isValidPhone("5876543210"), "must start with 6-9");
        assertFalse(InputValidator.isValidPhone("987654321"), "must be 10 digits");
        assertFalse(InputValidator.isValidPhone("98765432101"));
        assertFalse(InputValidator.isValidPhone("98a6543210"));
    }

    @Test
    @DisplayName("Impossible calendar dates are rejected")
    void validatesRealDates() {
        assertTrue(InputValidator.isValidDate("2024-02-29"));
        assertFalse(InputValidator.isValidDate("2023-02-29"));
        assertFalse(InputValidator.isValidDate("2024-02-31"));
        assertFalse(InputValidator.isValidDate("13-12-2026"));
        assertFalse(InputValidator.isValidDate("1899-12-31"));
        assertFalse(InputValidator.isValidDate(null));
    }

    @Test
    void validatesAmounts() {
        assertTrue(InputValidator.isValidAmount(new BigDecimal("0.01")));
        assertFalse(InputValidator.isValidAmount(BigDecimal.ZERO));
        assertFalse(InputValidator.isValidAmount(new BigDecimal("-5")));
        assertFalse(InputValidator.isValidAmount(null));
    }

    @Test
    void validatesQuantities() {
        assertTrue(InputValidator.isValidQuantity(1));
        assertFalse(InputValidator.isValidQuantity(0));
        assertFalse(InputValidator.isValidQuantity(-3));
    }

    @Test
    void enforcesPasswordPolicy() {
        assertTrue(InputValidator.isStrongPassword("billbuddy1"));
        assertFalse(InputValidator.isStrongPassword("short1"), "less than 8 characters");
        assertFalse(InputValidator.isStrongPassword("onlyletters"), "needs a digit");
        assertFalse(InputValidator.isStrongPassword("12345678"), "needs a letter");
        assertFalse(InputValidator.isStrongPassword(null));
    }

    @Test
    void validatesUsernames() {
        assertTrue(InputValidator.isValidUsername("ayush_99"));
        assertFalse(InputValidator.isValidUsername("ab"));
        assertFalse(InputValidator.isValidUsername("has space"));
        assertFalse(InputValidator.isValidUsername("symbol!"));
    }

    @Test
    void validatesPaymentMethods() {
        assertTrue(InputValidator.isValidPaymentMethod("upi"));
        assertTrue(InputValidator.isValidPaymentMethod("BANK_TRANSFER"));
        assertFalse(InputValidator.isValidPaymentMethod("BITCOIN"));
        assertFalse(InputValidator.isValidPaymentMethod(null));
    }

    @Test
    void validatesInvoiceStatuses() {
        assertTrue(InputValidator.isValidInvoiceStatus("partially_paid"));
        assertTrue(InputValidator.isValidInvoiceStatus("OVERDUE"));
        assertFalse(InputValidator.isValidInvoiceStatus("LOST"));
    }

    @Test
    void validatesFrequencies() {
        assertTrue(InputValidator.isValidFrequency("weekly"));
        assertTrue(InputValidator.isValidFrequency("MONTHLY"));
        assertTrue(InputValidator.isValidFrequency("Yearly"));
        assertFalse(InputValidator.isValidFrequency("DAILY"));
        assertFalse(InputValidator.isValidFrequency(null));
    }

    @Test
    void normalisesPaymentMethodAliases() {
        assertEquals("UPI", InputValidator.normaliseMethod("upi"));
        assertEquals("BANK_TRANSFER", InputValidator.normaliseMethod("bank transfer"));
        assertEquals("DEBIT_CARD", InputValidator.normaliseMethod("debit card"));
        assertEquals("CREDIT_CARD", InputValidator.normaliseMethod("CREDIT_CARD"));
        assertNull(InputValidator.normaliseMethod(null));
    }

    @Test
    void parsesValuesSafely() {
        assertEquals(42, InputValidator.parseIntSafe(" 42 "));
        assertEquals(-1, InputValidator.parseIntSafe("abc"));
        assertEquals(-1, InputValidator.parseIntSafe(null));
        assertEquals(new BigDecimal("12.50"), InputValidator.parseBigDecimalSafe("12.50"));
        assertNull(InputValidator.parseBigDecimalSafe("twelve"));
        assertEquals("2026-12-13", InputValidator.parseDateOrNull("2026-12-13").toString());
        assertNull(InputValidator.parseDateOrNull("2026-02-31"));
    }
}
