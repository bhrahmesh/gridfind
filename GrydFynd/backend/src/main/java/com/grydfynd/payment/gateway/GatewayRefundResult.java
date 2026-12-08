package com.grydfynd.payment.gateway;

import java.time.Instant;

public record GatewayRefundResult(
        String gatewayName,
        String gatewayRefundId,
        String gatewayPaymentId,
        int amountPaise,
        String currency,
        GatewayRefundStatus status,
        String failureCode,
        String failureReason,
        Instant processedAt,
        String refundReferenceNote,
        String rawSanitizedJson
) {}
