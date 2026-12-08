package com.grydfynd.booking.enums;

public enum BookingSource {
    CUSTOMER_APP,
    STAFF_POS,
    PHONE,
    WALK_IN,
    WHATSAPP,
    OWNER_CREATED,
    EXTERNAL;

    public boolean isAssistedSource() {
        return this != CUSTOMER_APP;
    }
}
