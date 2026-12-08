package com.grydfynd.financial.commission;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.commission.entity.CommissionPolicy;
import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.commission.enums.ApplicablePaymentSources;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.commission.enums.CommissionSnapshotStatus;
import com.grydfynd.financial.commission.enums.RefundReversalPolicy;
import com.grydfynd.financial.commission.repository.CommissionSnapshotRepository;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

@Service
public class CommissionCalculationService {

    private static final BigInteger TEN_THOUSAND = BigInteger.valueOf(10_000L);

    private final CommissionPolicyService policyService;
    private final CommissionSnapshotRepository snapshotRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final FinancialAuditService auditService;

    public CommissionCalculationService(
            CommissionPolicyService policyService,
            CommissionSnapshotRepository snapshotRepository,
            PaymentCompensationRepository compensationRepository,
            FinancialAuditService auditService) {
        this.policyService = policyService;
        this.snapshotRepository = snapshotRepository;
        this.compensationRepository = compensationRepository;
        this.auditService = auditService;
    }

    public static long computeCommissionPaise(long eligiblePaise, int rateBps) {
        if (eligiblePaise <= 0 || rateBps <= 0) {
            return 0L;
        }
        return BigInteger.valueOf(eligiblePaise)
                .multiply(BigInteger.valueOf(rateBps))
                .divide(TEN_THOUSAND)
                .longValueExact();
    }

    public static boolean isSourceApplicable(ApplicablePaymentSources policySources, PaymentVerificationType verificationType) {
        if (policySources == null || verificationType == null) {
            return false;
        }
        boolean isGateway = verificationType == PaymentVerificationType.GATEWAY_VERIFIED
                || verificationType == PaymentVerificationType.SIMULATED_DEV;
        boolean isOffline = verificationType == PaymentVerificationType.STAFF_RECORDED;
        return switch (policySources) {
            case ONLINE_ONLY -> isGateway;
            case OFFLINE_ONLY -> isOffline;
            case ALL_SOURCES -> isGateway || isOffline;
        };
    }

    @Transactional
    public CommissionSnapshot ensureSnapshotForPayment(PaymentRecord pr, boolean forceHistoricalUnclassified) {
        Optional<CommissionSnapshot> existing = snapshotRepository.findByPaymentRecordId(pr.getId());
        if (existing.isPresent()) {
            return existing.get();
        }

        boolean unallocatedCompensation = pr.isLateCapture()
                || compensationRepository.findByPaymentRecordId(pr.getId()).isPresent();

        if (unallocatedCompensation) {
            return saveSnapshot(
                    pr, null, 1, 0,
                    "UNALLOCATED_COMPENSATION",
                    ApplicablePaymentSources.ONLINE_ONLY,
                    0L, 0L,
                    CommissionSnapshotStatus.NOT_APPLICABLE,
                    CommissionRecognitionEvent.ON_CAPTURE,
                    RefundReversalPolicy.NONE
            );
        }

        if (forceHistoricalUnclassified) {
            return saveSnapshot(
                    pr, null, 0, 0,
                    "HISTORICAL_UNCLASSIFIED",
                    ApplicablePaymentSources.ONLINE_ONLY,
                    pr.getAmountPaise(), 0L,
                    CommissionSnapshotStatus.UNCLASSIFIED,
                    CommissionRecognitionEvent.ON_CAPTURE,
                    RefundReversalPolicy.NONE
            );
        }

        Instant policyEvalTime = pr.getCapturedAt() != null ? pr.getCapturedAt() : pr.getReceivedAt();
        Optional<CommissionPolicy> policyOpt = policyService.resolveEffectivePolicy(pr.getTenant().getId(), policyEvalTime);

        if (policyOpt.isEmpty()) {
            return saveSnapshot(
                    pr, null, 0, 0,
                    "NO_ACTIVE_POLICY",
                    ApplicablePaymentSources.ONLINE_ONLY,
                    pr.getAmountPaise(), 0L,
                    CommissionSnapshotStatus.NOT_APPLICABLE,
                    CommissionRecognitionEvent.ON_CAPTURE,
                    RefundReversalPolicy.NONE
            );
        }

        CommissionPolicy policy = policyOpt.get();
        boolean applicable = isSourceApplicable(policy.getApplicablePaymentSources(), pr.getVerificationType());
        long eligible = applicable ? (long) pr.getAmountPaise() : 0L;
        long commission = applicable ? computeCommissionPaise(eligible, policy.getRateBasisPoints()) : 0L;

        return saveSnapshot(
                pr,
                policy,
                policy.getPolicyVersion(),
                applicable ? policy.getRateBasisPoints() : 0,
                policy.getCalculationBasis(),
                policy.getApplicablePaymentSources(),
                eligible,
                commission,
                applicable && commission > 0 ? CommissionSnapshotStatus.ESTIMATED : CommissionSnapshotStatus.NOT_APPLICABLE,
                policy.getRecognitionEvent(),
                policy.getRefundReversalPolicy()
        );
    }

    @Transactional
    public void markCommissionRecognized(CommissionSnapshot snapshot, long recognizedDelta, User actor, ActorType actorType, String correlationId) {
        if (recognizedDelta <= 0) return;
        CommissionSnapshot locked = snapshotRepository.findByPaymentRecordIdForUpdate(snapshot.getPaymentRecord().getId())
                .orElse(snapshot);
        long nextRecognized = Math.min(locked.getCommissionAmountPaise(), locked.getRecognizedCommissionPaise() + recognizedDelta);
        locked.setRecognizedCommissionPaise(nextRecognized);
        if (nextRecognized > 0 && locked.getStatus() == CommissionSnapshotStatus.ESTIMATED) {
            locked.setStatus(CommissionSnapshotStatus.RECOGNIZED);
        }
        locked.setUpdatedAt(Instant.now());
        snapshotRepository.save(locked);

        auditService.record(
                locked.getTenant(),
                "COMMISSION_SNAPSHOT",
                locked.getId(),
                "COMMISSION_RECOGNIZED",
                actor,
                actorType,
                recognizedDelta,
                locked.getCurrency(),
                Map.of("paymentRecordId", locked.getPaymentRecord().getId().toString()),
                correlationId
        );
    }

    /**
     * Deterministic cumulative integer rounding calculation for refund/correction commission reversal.
     * Ensures multiple partial refunds summing to full payment leave 0 paise dust and never exceed recognized commission.
     */
    public long computeReversalDeltaPaise(CommissionSnapshot snapshot, long cumulativeRefundOrAdjustedPaise) {
        long recognized = snapshot.getRecognizedCommissionPaise();
        long alreadyReversed = snapshot.getReversedCommissionPaise();
        long remainingReversible = Math.max(0L, recognized - alreadyReversed);
        if (remainingReversible <= 0 || cumulativeRefundOrAdjustedPaise <= 0 || snapshot.getEligibleAmountPaise() <= 0) {
            return 0L;
        }

        long targetCumulativeReversed = switch (snapshot.getRefundReversalPolicy()) {
            case NONE -> 0L;
            case FULL_ONLY -> cumulativeRefundOrAdjustedPaise >= snapshot.getEligibleAmountPaise() ? recognized : 0L;
            case PROPORTIONAL -> {
                if (cumulativeRefundOrAdjustedPaise >= snapshot.getEligibleAmountPaise()) {
                    yield recognized;
                }
                yield BigInteger.valueOf(recognized)
                        .multiply(BigInteger.valueOf(cumulativeRefundOrAdjustedPaise))
                        .divide(BigInteger.valueOf(snapshot.getEligibleAmountPaise()))
                        .longValueExact();
            }
        };

        long clampedTarget = Math.min(recognized, Math.max(alreadyReversed, targetCumulativeReversed));
        return Math.min(remainingReversible, Math.max(0L, clampedTarget - alreadyReversed));
    }

    @Transactional
    public void recordCommissionReversal(CommissionSnapshot snapshot, long reversedDelta, User actor, ActorType actorType, String correlationId) {
        if (reversedDelta <= 0) return;
        CommissionSnapshot locked = snapshotRepository.findByPaymentRecordIdForUpdate(snapshot.getPaymentRecord().getId())
                .orElse(snapshot);
        if (reversedDelta > locked.remainingReversibleCommissionPaise()) {
            throw new IllegalStateException(
                    "Commission reversal (" + reversedDelta + ") exceeds remaining reversible commission ("
                            + locked.remainingReversibleCommissionPaise() + ").");
        }
        long nextReversed = locked.getReversedCommissionPaise() + reversedDelta;
        locked.setReversedCommissionPaise(nextReversed);
        locked.setStatus(nextReversed >= locked.getRecognizedCommissionPaise()
                ? CommissionSnapshotStatus.FULLY_REVERSED
                : CommissionSnapshotStatus.PARTIALLY_REVERSED);
        locked.setUpdatedAt(Instant.now());
        snapshotRepository.save(locked);

        auditService.record(
                locked.getTenant(),
                "COMMISSION_SNAPSHOT",
                locked.getId(),
                "COMMISSION_REVERSED",
                actor,
                actorType,
                reversedDelta,
                locked.getCurrency(),
                Map.of("paymentRecordId", locked.getPaymentRecord().getId().toString(), "cumulativeReversed", nextReversed),
                correlationId
        );
    }

    private CommissionSnapshot saveSnapshot(
            PaymentRecord pr,
            CommissionPolicy policy,
            int policyVersion,
            int rateBps,
            String basis,
            ApplicablePaymentSources sources,
            long eligiblePaise,
            long commissionPaise,
            CommissionSnapshotStatus status,
            CommissionRecognitionEvent recEvent,
            RefundReversalPolicy revPolicy) {
        CommissionSnapshot cs = new CommissionSnapshot();
        cs.setBooking(pr.getBooking());
        cs.setPaymentRecord(pr);
        cs.setTenant(pr.getTenant());
        cs.setCommissionPolicy(policy);
        cs.setPolicyVersion(policyVersion);
        cs.setRateBasisPoints(rateBps);
        cs.setCalculationBasis(basis);
        cs.setApplicablePaymentSources(sources);
        cs.setEligibleAmountPaise(eligiblePaise);
        cs.setCommissionAmountPaise(commissionPaise);
        cs.setCurrency(pr.getCurrency());
        cs.setStatus(status);
        cs.setRecognitionEvent(recEvent);
        cs.setRefundReversalPolicy(revPolicy);
        CommissionSnapshot saved = snapshotRepository.save(cs);

        auditService.record(
                pr.getTenant(),
                "COMMISSION_SNAPSHOT",
                saved.getId(),
                "COMMISSION_SNAPSHOT_CREATED",
                null,
                ActorType.SYSTEM,
                commissionPaise,
                pr.getCurrency(),
                Map.of(
                        "paymentRecordId", pr.getId().toString(),
                        "rateBps", rateBps,
                        "status", status.name()
                ),
                pr.getCorrelationId()
        );
        return saved;
    }
}
