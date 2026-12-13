package com.billbuddy.exception;

/**
 * Thrown when a requested record does not exist or is not owned by the caller.
 * Mapped to HTTP 404.
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }

    public static NotFoundException of(String entity, Object id) {
        return new NotFoundException(entity + " with id " + id + " was not found.");
    }
}
