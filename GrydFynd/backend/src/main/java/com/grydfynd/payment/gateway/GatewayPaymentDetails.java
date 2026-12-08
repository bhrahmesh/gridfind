package com.grydfynd.payment.gateway;

import java.time.Instant;

public record GatewayPaymentDetails(
        String gatewayName,
        String gatewayPaymentId,
        String gatewayOrderId,
        int amountPaise,
        String currency,
        GatewayPaymentStatus status,
        String method,
        String errorCode,
        String errorDescription,
        Instant capturedAt,
        String rawSanitizedJson
) {}
