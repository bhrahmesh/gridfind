package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.UUID;

public record ReconciliationCaseResponse(
        UUID caseId,
        String caseNumber,
        UUID tenantId,
        String tenantName,
        UUID bookingId,
        String bookingReference,
        UUID paymentAttemptId,
        UUID paymentRecordId,
        UUID refundId,
        String refundReference,
        UUID webhookEventId,
        UUID reconciliationWorkId,
        String workStatus,
        String caseType,
        String status,
        int attemptCount,
        Instant lastAttemptedAt,
        String sanitizedFailureReason,
        String resolutionNotes,
        UUID resolvedByUserId,
        String resolvedByUserName,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt
) {}
