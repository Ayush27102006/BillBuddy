package com.billbuddy.util;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Central input validation.
 *
 * <p>Regex {@link Pattern}s are compiled once (static) and reused — compiling a
 * pattern inside a loop is a classic performance bug.</p>
 */
public class InputValidator {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_.]{3,30}$");

    private static final Set<String> PAYMENT_METHODS =
            Set.of("CASH", "UPI", "CARD", "DEBIT_CARD", "CREDIT_CARD", "BANK_TRANSFER");
    private static final Set<String> INVOICE_STATUSES =
            Set.of("DRAFT", "UNPAID", "PARTIALLY_PAID", "PAID", "CANCELLED", "OVERDUE");

    private InputValidator() {
    }

    public static boolean isValidString(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static boolean isValidEmail(String email) {
        return email != null && EMAIL_PATTERN.matcher(email.trim()).matches();
    }

    public static boolean isValidPhone(String phone) {
        return phone != null && PHONE_PATTERN.matcher(phone.trim()).matches();
    }

    public static boolean isValidUsername(String username) {
        return username != null && USERNAME_PATTERN.matcher(username.trim()).matches();
    }

    public static boolean isValidAmount(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean isValidQuantity(int quantity) {
        return quantity > 0;
    }

    /**
     * Strict calendar validation using {@link LocalDate#parse}.
     *
     * <p>The original regex-only check accepted impossible dates such as
     * {@code 2024-02-31}, which MySQL then rejected with an ugly SQL error.
     * Parsing catches those before they reach the database.</p>
     */
    public static boolean isValidDate(String dateStr) {
        if (dateStr == null || !DATE_PATTERN.matcher(dateStr.trim()).matches()) {
            return false;
        }
        try {
            LocalDate parsed = LocalDate.parse(dateStr.trim());
            return parsed.getYear() >= 1900 && parsed.getYear() <= 2100;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public static boolean isValidTransactionType(String type) {
        return "INCOME".equalsIgnoreCase(type) || "EXPENSE".equalsIgnoreCase(type);
    }

    public static boolean isValidCategoryType(String type) {
        return isValidTransactionType(type);
    }

    public static boolean isValidPaymentMethod(String method) {
        return method != null && PAYMENT_METHODS.contains(method.trim().toUpperCase());
    }

    public static boolean isValidInvoiceStatus(String status) {
        return status != null && INVOICE_STATUSES.contains(status.trim().toUpperCase());
    }

    public static boolean isValidFrequency(String frequency) {
        return frequency != null
                && (frequency.equalsIgnoreCase("WEEKLY")
                || frequency.equalsIgnoreCase("MONTHLY")
                || frequency.equalsIgnoreCase("YEARLY"));
    }

    /** Minimum password policy: 8+ chars, at least one letter and one digit. */
    public static boolean isStrongPassword(String password) {
        if (password == null || password.length() < 8) {
            return false;
        }
        boolean letter = password.chars().anyMatch(Character::isLetter);
        boolean digit = password.chars().anyMatch(Character::isDigit);
        return letter && digit;
    }

    public static int parseIntSafe(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            return -1;
        }
    }

    public static BigDecimal parseBigDecimalSafe(String value) {
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
    }

    /** Parses an optional ISO date, returning null for blank/invalid input. */
    public static LocalDate parseDateOrNull(String value) {
        if (!isValidDate(value)) {
            return null;
        }
        return LocalDate.parse(value.trim());
    }

    public static String normaliseMethod(String method) {
        if (method == null) {
            return null;
        }
        return switch (method.trim().toUpperCase()) {
            case "CASH" -> "CASH";
            case "UPI" -> "UPI";
            case "CARD", "DEBIT CARD", "DEBIT_CARD" -> "DEBIT_CARD";
            case "CREDIT CARD", "CREDIT_CARD" -> "CREDIT_CARD";
            case "BANK TRANSFER", "BANK_TRANSFER", "NETBANKING" -> "BANK_TRANSFER";
            default -> method.trim().toUpperCase();
        };
    }
}
