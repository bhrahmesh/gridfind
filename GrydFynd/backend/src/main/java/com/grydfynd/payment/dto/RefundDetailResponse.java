package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RefundDetailResponse(
        RefundResponse refund,
        String bookingStatus,
        Instant slotStartTime,
        Instant slotEndTime,
        String customerName,
        int paymentGrossPaise,
        int paymentValidCollectedPaise,
        int paymentRemainingRefundablePaise,
        String paymentGatewayId,
        List<AuditEventDto> auditEvents,
        List<PaymentCorrectionResponse> paymentCorrections
) {
    public record AuditEventDto(
            UUID id,
            String previousStatus,
            String newStatus,
            String actorType,
            String actorName,
            int amountPaise,
            String reason,
            String correlationId,
            Instant createdAt
    ) {}
}
