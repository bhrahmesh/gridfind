package com.grydfynd.payment.enums;

public enum RefundStatus {
    REQUESTED,
    PROCESSING,
    PROCESSED,
    FAILED,
    RECONCILIATION_REQUIRED;

    public boolean reservesCapacity() {
        return this != FAILED;
    }

    public boolean isTerminal() {
        return this == PROCESSED || this == FAILED;
    }

    public boolean canTransitionTo(RefundStatus next) {
        if (this == next) {
            return true;
        }
        return switch (this) {
            case REQUESTED -> next == PROCESSING || next == PROCESSED || next == FAILED || next == RECONCILIATION_REQUIRED;
            case PROCESSING -> next == PROCESSED || next == FAILED || next == RECONCILIATION_REQUIRED;
            case RECONCILIATION_REQUIRED -> next == PROCESSING || next == PROCESSED || next == FAILED;
            case PROCESSED, FAILED -> false;
        };
    }
}
