package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID refundId,
        String refundReference,
        UUID tenantId,
        UUID bookingId,
        String bookingReference,
        UUID paymentRecordId,
        UUID compensationId,
        int amountPaise,
        String currency,
        String refundMethod,
        String verificationType,
        String refundStatus,
        String refundReason,
        String refundNotes,
        String gatewayProvider,
        String gatewayRefundId,
        String externalTransactionRef,
        String correlationReference,
        String failureCode,
        String failureReason,
        UUID requestedByUserId,
        String requestedByUserName,
        Instant requestedAt,
        Instant processedAt,
        Instant createdAt,
        Instant updatedAt,
        String groundName,
        String venueName
) {}
