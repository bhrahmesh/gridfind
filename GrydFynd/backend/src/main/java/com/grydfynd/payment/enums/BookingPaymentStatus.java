package com.grydfynd.payment.enums;

public enum BookingPaymentStatus {
    UNPAID,
    PARTIALLY_PAID,
    PAID;

    public static BookingPaymentStatus derive(int totalPricePaise, int collectedPaise) {
        if (collectedPaise <= 0) {
            return UNPAID;
        }
        if (collectedPaise >= totalPricePaise) {
            return PAID;
        }
        return PARTIALLY_PAID;
    }
}
