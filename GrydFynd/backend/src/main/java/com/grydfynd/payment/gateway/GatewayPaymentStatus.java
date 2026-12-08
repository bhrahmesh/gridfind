package com.grydfynd.payment.gateway;

public enum GatewayPaymentStatus {
    CREATED,
    AUTHORIZED,
    CAPTURED,
    REFUNDED,
    FAILED,
    UNKNOWN
}
