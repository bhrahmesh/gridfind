package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.CancellationReasonCode;
import com.grydfynd.booking.service.CancellationPolicyService;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.CancellationCalculationBasis;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundAllocationStrategy;
import com.grydfynd.payment.repository.PaymentCorrectionRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.RefundRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Computes cancellation refund eligibility, tier percentages, integer paise refund/charge splits,
 * per-payment remaining refundable balances (after corrections and prior refunds),
 * and deterministic mixed-payment allocation plans.
 */
@Service
public class RefundEligibilityService {

    private final CancellationPolicyService policyService;
    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final RefundRepository refundRepository;

    public RefundEligibilityService(
            CancellationPolicyService policyService,
            PaymentRecordRepository paymentRecordRepository,
            PaymentCorrectionRepository correctionRepository,
            RefundRepository refundRepository) {
        this.policyService = policyService;
        this.paymentRecordRepository = paymentRecordRepository;
        this.correctionRepository = correctionRepository;
        this.refundRepository = refundRepository;
    }

    public record PaymentBalanceSummary(
            UUID paymentRecordId,
            int grossRecordedPaise,
            int correctionDeltaPaise,
            int validCollectedPaise,
            int reservedOrProcessedRefundPaise,
            int processedRefundPaise,
            int remainingRefundablePaise
    ) {}

    public record PaymentAllocationLine(
            UUID paymentRecordId,
            PaymentMethod paymentMethod,
            PaymentVerificationType verificationType,
            int grossAmountPaise,
            int validCollectedPaise,
            int alreadyReservedPaise,
            int remainingRefundablePaise,
            int allocatedRefundPaise,
            Instant receivedAt,
            String gatewayName,
            String gatewayPaymentId
    ) {}

    public record RefundCalculationResult(
            UUID bookingId,
            String bookingReference,
            CancellationPolicyService.EffectivePolicy policy,
            boolean customerInitiated,
            CancellationReasonCode reasonCode,
            long secondsBeforeStart,
            int matchedRefundBps,
            String matchedTierLabel,
            boolean allowed,
            String disallowReason,
            int bookingValuePaise,
            int grossCollectedPaise,
            int correctionDeltaPaise,
            int validCollectedPaise,
            int alreadyRefundedOrReservedPaise,
            int maxAdditionalRefundPaise,
            int calculatedRefundPaise,
            int cancellationChargePaise,
            List<PaymentAllocationLine> allocations
    ) {}

    @Transactional(readOnly = true)
    public PaymentBalanceSummary computePaymentBalance(PaymentRecord pr) {
        int gross = pr.getAmountPaise();
        int corrections = correctionRepository.sumCorrectionDeltaByPaymentRecordId(pr.getId());
        int validCollected = Math.max(0, gross - corrections);
        int reservedOrProcessed = refundRepository.sumReservedAndProcessedByPaymentRecordId(pr.getId());
        int processed = refundRepository.sumProcessedByPaymentRecordId(pr.getId());
        int remaining = Math.max(0, validCollected - reservedOrProcessed);
        return new PaymentBalanceSummary(pr.getId(), gross, corrections, validCollected, reservedOrProcessed, processed, remaining);
    }

    @Transactional(readOnly = true)
    public RefundCalculationResult evaluateCancellationEligibility(
            BookingDetails booking,
            boolean customerInitiated,
            CancellationReasonCode reasonCode,
            Instant evaluationTime) {

        Instant now = evaluationTime != null ? evaluationTime : Instant.now();
        CancellationPolicyService.EffectivePolicy policy = policyService.resolveEffectivePolicy(booking);
        List<PaymentRecord> records = paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(booking.getId());

        return computeCalculation(booking, records, policy, customerInitiated, reasonCode, now, null);
    }

    /**
     * Evaluates refund eligibility using caller-loaded (potentially FOR UPDATE locked) payment records.
     */
    @Transactional(readOnly = true)
    public RefundCalculationResult computeCalculation(
            BookingDetails booking,
            List<PaymentRecord> records,
            CancellationPolicyService.EffectivePolicy policy,
            boolean customerInitiated,
            CancellationReasonCode reasonCode,
            Instant evaluationTime,
            Integer overrideTotalRefundPaise) {

        Instant startTime = booking.getReservation().getStartTime();
        long secondsBeforeStart = Duration.between(evaluationTime, startTime).getSeconds();

        CancellationReasonCode effectiveReason = reasonCode != null
                ? reasonCode
                : (customerInitiated ? CancellationReasonCode.CUSTOMER_REQUESTED : CancellationReasonCode.VENUE_REQUESTED);

        int grossTotal = 0;
        int correctionTotal = 0;
        int validCollectedTotal = 0;
        int reservedOrProcessedTotal = 0;

        List<PaymentAllocationLine> candidateLines = new ArrayList<>();
        for (PaymentRecord pr : records) {
            PaymentBalanceSummary bal = computePaymentBalance(pr);
            grossTotal += bal.grossRecordedPaise();
            correctionTotal += bal.correctionDeltaPaise();
            validCollectedTotal += bal.validCollectedPaise();
            reservedOrProcessedTotal += bal.reservedOrProcessedRefundPaise();
            candidateLines.add(new PaymentAllocationLine(
                    pr.getId(),
                    pr.getPaymentMethod(),
                    pr.getVerificationType(),
                    bal.grossRecordedPaise(),
                    bal.validCollectedPaise(),
                    bal.reservedOrProcessedRefundPaise(),
                    bal.remainingRefundablePaise(),
                    0,
                    pr.getReceivedAt(),
                    pr.getGatewayName(),
                    pr.getGatewayPaymentId()
            ));
        }

        int maxAdditionalRefund = Math.max(0, validCollectedTotal - reservedOrProcessedTotal);

        boolean allowed = true;
        String disallowReason = null;
        if (customerInitiated && secondsBeforeStart <= 0) {
            allowed = false;
            disallowReason = "Customer self-cancellation is not permitted once the booked slot start time has arrived.";
        }

        TierMatch tierMatch = resolveTier(policy, customerInitiated, effectiveReason, secondsBeforeStart);

        int calculatedRefund;
        int cancellationCharge;
        if (!allowed) {
            calculatedRefund = 0;
            cancellationCharge = 0;
        } else if (overrideTotalRefundPaise != null) {
            if (overrideTotalRefundPaise < 0) {
                throw new IllegalArgumentException("Override refund amount cannot be negative.");
            }
            if (overrideTotalRefundPaise > maxAdditionalRefund) {
                throw new IllegalArgumentException("Requested refund exceeds remaining refundable balance (" + maxAdditionalRefund + " paise).");
            }
            calculatedRefund = overrideTotalRefundPaise;
            cancellationCharge = Math.max(0, maxAdditionalRefund - calculatedRefund);
        } else if (maxAdditionalRefund == 0) {
            calculatedRefund = 0;
            cancellationCharge = 0;
        } else {
            long entitlement = computeEntitlementPaise(
                    booking.getPriceSnapshotPaise(),
                    validCollectedTotal,
                    maxAdditionalRefund,
                    tierMatch.bps(),
                    policy.calculationBasis()
            );
            calculatedRefund = (int) Math.min(maxAdditionalRefund, Math.max(0L, entitlement));
            cancellationCharge = Math.max(0, maxAdditionalRefund - calculatedRefund);
        }

        List<PaymentAllocationLine> allocated = allocateAmount(
                candidateLines,
                calculatedRefund,
                policy.allocationStrategy()
        );

        return new RefundCalculationResult(
                booking.getId(),
                booking.getBookingReference(),
                policy,
                customerInitiated,
                effectiveReason,
                secondsBeforeStart,
                tierMatch.bps(),
                tierMatch.label(),
                allowed,
                disallowReason,
                booking.getPriceSnapshotPaise(),
                grossTotal,
                correctionTotal,
                validCollectedTotal,
                reservedOrProcessedTotal,
                maxAdditionalRefund,
                calculatedRefund,
                cancellationCharge,
                allocated
        );
    }

    public List<PaymentAllocationLine> allocateAmount(
            List<PaymentAllocationLine> candidates,
            int targetRefundPaise,
            RefundAllocationStrategy strategy) {

        if (targetRefundPaise <= 0 || candidates.isEmpty()) {
            return candidates.stream()
                    .filter(c -> c.remainingRefundablePaise() > 0)
                    .toList();
        }

        List<PaymentAllocationLine> eligible = candidates.stream()
                .filter(c -> c.remainingRefundablePaise() > 0)
                .toList();
        if (eligible.isEmpty()) {
            return List.of();
        }

        Comparator<PaymentAllocationLine> gatewayFirstCmp = Comparator
                .comparingInt((PaymentAllocationLine l) -> isGatewayBacked(l.verificationType()) ? 0 : 1)
                .thenComparing(PaymentAllocationLine::receivedAt, Comparator.reverseOrder())
                .thenComparing(PaymentAllocationLine::paymentRecordId);

        Comparator<PaymentAllocationLine> mostRecentCmp = Comparator
                .comparing(PaymentAllocationLine::receivedAt, Comparator.reverseOrder())
                .thenComparing(PaymentAllocationLine::paymentRecordId);

        List<PaymentAllocationLine> ordered = new ArrayList<>(eligible);
        if (strategy == RefundAllocationStrategy.PROPORTIONAL) {
            return allocateProportionally(ordered, targetRefundPaise);
        } else if (strategy == RefundAllocationStrategy.MOST_RECENT_FIRST) {
            ordered.sort(mostRecentCmp);
        } else {
            ordered.sort(gatewayFirstCmp);
        }

        int remaining = targetRefundPaise;
        List<PaymentAllocationLine> result = new ArrayList<>();
        for (PaymentAllocationLine line : ordered) {
            int alloc = Math.min(remaining, line.remainingRefundablePaise());
            remaining -= alloc;
            if (alloc > 0) {
                result.add(withAllocation(line, alloc));
            }
        }
        return result;
    }

    private List<PaymentAllocationLine> allocateProportionally(List<PaymentAllocationLine> lines, int targetRefundPaise) {
        long totalRemaining = 0L;
        for (PaymentAllocationLine l : lines) {
            totalRemaining += l.remainingRefundablePaise();
        }
        if (totalRemaining <= 0L) {
            return List.of();
        }
        int cappedTarget = (int) Math.min(targetRefundPaise, totalRemaining);

        record Share(PaymentAllocationLine line, int baseAlloc, long remainderNum) {}
        List<Share> shares = new ArrayList<>(lines.size());
        int allocatedSum = 0;

        for (PaymentAllocationLine line : lines) {
            long num = (long) cappedTarget * line.remainingRefundablePaise();
            int base = (int) (num / totalRemaining);
            long rem = num % totalRemaining;
            base = Math.min(base, line.remainingRefundablePaise());
            allocatedSum += base;
            shares.add(new Share(line, base, rem));
        }

        int leftover = cappedTarget - allocatedSum;
        List<Share> sortedForRemainder = new ArrayList<>(shares);
        sortedForRemainder.sort(Comparator
                .comparingLong(Share::remainderNum).reversed()
                .thenComparingInt(s -> isGatewayBacked(s.line().verificationType()) ? 0 : 1)
                .thenComparing(s -> s.line().paymentRecordId()));

        Map<UUID, Integer> finalAlloc = new LinkedHashMap<>();
        for (Share s : shares) {
            finalAlloc.put(s.line().paymentRecordId(), s.baseAlloc());
        }
        int idx = 0;
        while (leftover > 0 && idx < sortedForRemainder.size()) {
            Share s = sortedForRemainder.get(idx++);
            UUID id = s.line().paymentRecordId();
            int cur = finalAlloc.get(id);
            if (cur < s.line().remainingRefundablePaise()) {
                finalAlloc.put(id, cur + 1);
                leftover--;
            }
        }

        List<PaymentAllocationLine> out = new ArrayList<>();
        for (PaymentAllocationLine line : lines) {
            int amt = finalAlloc.getOrDefault(line.paymentRecordId(), 0);
            if (amt > 0) {
                out.add(withAllocation(line, amt));
            }
        }
        return out;
    }

    private long computeEntitlementPaise(
            int bookingValuePaise,
            int validCollectedPaise,
            int maxAdditionalRefundPaise,
            int bps,
            CancellationCalculationBasis basis) {

        if (basis == CancellationCalculationBasis.BOOKING_VALUE_FEE) {
            int retainedBps = Math.max(0, 10_000 - bps);
            long feePaise = ((long) bookingValuePaise * retainedBps) / 10_000L;
            long refundable = Math.max(0L, (long) validCollectedPaise - feePaise);
            return Math.min(maxAdditionalRefundPaise, refundable);
        }

        long rawEntitlement = ((long) validCollectedPaise * bps) / 10_000L;
        return Math.min(maxAdditionalRefundPaise, rawEntitlement);
    }

    private TierMatch resolveTier(
            CancellationPolicyService.EffectivePolicy policy,
            boolean customerInitiated,
            CancellationReasonCode reasonCode,
            long secondsBeforeStart) {

        if (!customerInitiated && reasonCode.isVenueForced()) {
            return new TierMatch(policy.venueForcedRefundBps(), "Venue-forced cancellation (" + (policy.venueForcedRefundBps() / 100) + "% refund)");
        }
        long tier1Sec = (long) policy.tier1MinHours() * 3600L;
        long tier2Sec = (long) policy.tier2MinHours() * 3600L;
        if (secondsBeforeStart >= tier1Sec) {
            return new TierMatch(policy.tier1RefundBps(), ">= " + policy.tier1MinHours() + "h before slot start");
        }
        if (secondsBeforeStart >= tier2Sec) {
            return new TierMatch(policy.tier2RefundBps(), policy.tier2MinHours() + "h-" + policy.tier1MinHours() + "h before slot start");
        }
        return new TierMatch(policy.tier3RefundBps(), "< " + policy.tier2MinHours() + "h before slot start");
    }

    private boolean isGatewayBacked(PaymentVerificationType type) {
        return type == PaymentVerificationType.GATEWAY_VERIFIED || type == PaymentVerificationType.SIMULATED_DEV;
    }

    private PaymentAllocationLine withAllocation(PaymentAllocationLine src, int allocatedPaise) {
        return new PaymentAllocationLine(
                src.paymentRecordId(),
                src.paymentMethod(),
                src.verificationType(),
                src.grossAmountPaise(),
                src.validCollectedPaise(),
                src.alreadyReservedPaise(),
                src.remainingRefundablePaise(),
                allocatedPaise,
                src.receivedAt(),
                src.gatewayName(),
                src.gatewayPaymentId()
        );
    }

    private record TierMatch(int bps, String label) {}
}
