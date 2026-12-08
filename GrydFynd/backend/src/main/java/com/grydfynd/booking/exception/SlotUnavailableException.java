package com.grydfynd.booking.exception;

/**
 * Thrown when a requested time slot is unavailable due to an overlapping
 * blocking reservation. Maps to HTTP 409 Conflict.
 */
public class SlotUnavailableException extends RuntimeException {

    public SlotUnavailableException(String message) {
        super(message);
    }

    public SlotUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
