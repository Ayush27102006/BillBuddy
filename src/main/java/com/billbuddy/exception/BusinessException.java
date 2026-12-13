package com.billbuddy.exception;

/**
 * Thrown when a request is well-formed but violates a business rule
 * (overpayment, duplicate email, deleting a customer that owns invoices...).
 * Mapped to HTTP 400 / 409.
 */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
