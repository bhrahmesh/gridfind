package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.UUID;

public record PaymentCorrectionResponse(
        UUID correctionId,
        UUID tenantId,
        UUID bookingId,
        UUID paymentRecordId,
        String correctionType,
        int correctionDeltaPaise,
        String reason,
        UUID correctedByUserId,
        String correctedByUserName,
        Instant createdAt
) {}
