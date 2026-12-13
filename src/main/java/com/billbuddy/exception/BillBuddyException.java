package com.billbuddy.exception;

/**
 * Base checked exception for recoverable BillBuddy business rule violations.
 *
 * <p>Demonstrates: custom checked exception, {@code throw}/{@code throws},
 * inheritance (extends {@link Exception}).</p>
 */
public class BillBuddyException extends Exception {

    private final String code;

    public BillBuddyException(String message) {
        this("BUSINESS_ERROR", message);
    }

    public BillBuddyException(String code, String message) {
        super(message);
        this.code = code;
    }

    public BillBuddyException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
