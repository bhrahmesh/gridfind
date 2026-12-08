package com.grydfynd.inventory.enums;

public enum SlotStatus {
    /** Slot is bookable */
    AVAILABLE,
    /** Slot is overlapped by an existing blocking reservation */
    UNAVAILABLE,
    /** Venue/ground is closed on this day or time */
    CLOSED,
    /** No active pricing rule covers this slot */
    UNPRICED,
    /** Slot start time is in the past */
    PAST
}
