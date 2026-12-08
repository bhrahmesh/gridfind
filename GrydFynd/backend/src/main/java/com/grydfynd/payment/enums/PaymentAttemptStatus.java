package com.grydfynd.payment.enums;

public enum PaymentAttemptStatus {
    CREATED,
    ORDER_CREATED,
    PENDING,
    AUTHORIZED,
    CAPTURED,
    FAILED,
    AMBIGUOUS,
    EXPIRED,
    CANCELLED;

    public boolean isTerminal() {
        return this == CAPTURED || this == EXPIRED || this == CANCELLED;
    }

    public boolean isUnresolved() {
        return this == CREATED || this == ORDER_CREATED || this == PENDING || this == AUTHORIZED || this == AMBIGUOUS;
    }
}
