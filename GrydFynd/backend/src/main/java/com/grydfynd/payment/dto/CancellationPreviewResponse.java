package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CancellationPreviewResponse(
        UUID bookingId,
        String bookingReference,
        boolean allowed,
        String disallowReason,
        boolean customerInitiated,
        String reasonCode,
        String policyName,
        int policyVersion,
        String calculationBasis,
        String allocationStrategy,
        boolean legacyFallback,
        long secondsBeforeStart,
        int matchedRefundBps,
        String matchedTierLabel,
        int bookingValuePaise,
        int grossCollectedPaise,
        int correctionDeltaPaise,
        int validCollectedPaise,
        int alreadyRefundedOrReservedPaise,
        int maxAdditionalRefundPaise,
        int expectedRefundPaise,
        int cancellationChargePaise,
        Instant evaluatedAt,
        List<AllocationLineDto> allocations
) {
    public record AllocationLineDto(
            UUID paymentRecordId,
            String paymentMethod,
            String verificationType,
            int grossAmountPaise,
            int validCollectedPaise,
            int alreadyReservedPaise,
            int remainingRefundablePaise,
            int allocatedRefundPaise,
            String gatewayName
    ) {}
}
