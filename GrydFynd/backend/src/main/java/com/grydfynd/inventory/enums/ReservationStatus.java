package com.grydfynd.inventory.enums;

public enum ReservationStatus {
    /** Slot held temporarily (awaiting payment) */
    HELD,
    /** Payment initiated but not confirmed */
    PAYMENT_PENDING,
    /** Booking fully confirmed */
    CONFIRMED,
    /** Slot blocked for maintenance or admin closure */
    MAINTENANCE,
    /** Booking cancelled — non-blocking */
    CANCELLED,
    /** Hold expired without payment — non-blocking */
    EXPIRED;

    public boolean isBlocking() {
        return this == HELD || this == PAYMENT_PENDING || this == CONFIRMED || this == MAINTENANCE;
    }
}
