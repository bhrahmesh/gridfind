package com.grydfynd.booking.exception;

/**
 * Thrown when a state transition is attempted that is not allowed by the
 * booking state machine (e.g. confirming an already-expired hold).
 * Maps to HTTP 409 Conflict.
 */
public class InvalidBookingStateException extends RuntimeException {

    public InvalidBookingStateException(String message) {
        super(message);
    }
}
