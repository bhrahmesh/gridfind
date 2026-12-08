package com.grydfynd.booking.enums;

public enum CancellationReasonCode {
    CUSTOMER_REQUESTED,
    VENUE_REQUESTED,
    MAINTENANCE_RELATED,
    OPERATIONAL_CLOSURE,
    FORCE_MAJEURE;

    public boolean isVenueForced() {
        return this != CUSTOMER_REQUESTED;
    }
}
