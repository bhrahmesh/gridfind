package com.grydfynd.booking.exception;

/**
 * Thrown when an idempotency-key is replayed with a different request body.
 * Maps to HTTP 422 Unprocessable Entity.
 */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String message) {
        super(message);
    }
}
