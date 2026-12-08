package com.grydfynd.payment.service;

import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.*;
import com.grydfynd.payment.enums.*;
import com.grydfynd.payment.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lease-based reconciliation work claim & fenced transition service backed by
 * PostgreSQL FOR UPDATE SKIP LOCKED. Prevents duplicate worker execution across instances
 * and moves retry-exhausted or permanent failures to MANUAL_REVIEW + ReconciliationCase.
 */
@Service
public class ReconciliationClaimService {

    private final ReconciliationWorkRepository workRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final RefundRepository refundRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final ReconciliationQueueService queueService;
    private final ReconciliationRetryPolicy retryPolicy;
    private final PaymentProperties properties;

    public ReconciliationClaimService(
            ReconciliationWorkRepository workRepository,
            PaymentAttemptRepository attemptRepository,
            RefundRepository refundRepository,
            WebhookEventRepository webhookEventRepository,
            PaymentCompensationRepository compensationRepository,
            ReconciliationQueueService queueService,
            ReconciliationRetryPolicy retryPolicy,
            PaymentProperties properties) {
        this.workRepository = workRepository;
        this.attemptRepository = attemptRepository;
        this.refundRepository = refundRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.compensationRepository = compensationRepository;
        this.queueService = queueService;
        this.retryPolicy = retryPolicy;
        this.properties = properties;
    }

    public record ClaimedWork(
            UUID workId,
            UUID claimToken,
            ReconciliationWorkType workType,
            UUID resourceId,
            UUID tenantId,
            UUID bookingId,
            int attemptCount,
            int maxAttempts
    ) {}

    @Transactional
    public List<ClaimedWork> claimBatch(String workerId, int batchSize) {
        List<UUID> ids = workRepository.claimNextWorkIds(batchSize);
        if (ids.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        Instant leaseExpiry = now.plusSeconds(Math.max(10, properties.getReconciliationLeaseSeconds()));
        List<ClaimedWork> claimed = new ArrayList<>(ids.size());

        for (UUID id : ids) {
            ReconciliationWork work = workRepository.findByIdForUpdate(id).orElse(null);
            if (work == null) {
                continue;
            }
            if (work.getStatus() == ReconciliationWorkStatus.RESOLVED
                    || work.getStatus() == ReconciliationWorkStatus.MANUAL_REVIEW
                    || work.getStatus() == ReconciliationWorkStatus.FAILED_PERMANENT) {
                continue;
            }
            if (work.getStatus() == ReconciliationWorkStatus.PROCESSING
                    && work.getLeaseExpiresAt() != null
                    && work.getLeaseExpiresAt().isAfter(now)) {
                continue;
            }

            UUID token = UUID.randomUUID();
            int nextAttemptCount = work.getAttemptCount() + 1;
            work.setStatus(ReconciliationWorkStatus.PROCESSING);
            work.setAttemptCount(nextAttemptCount);
            work.setLeaseOwner(workerId);
            work.setClaimToken(token);
            work.setLeaseExpiresAt(leaseExpiry);
            work.setLastAttemptAt(now);
            work.setUpdatedAt(now);
            workRepository.save(work);

            claimed.add(new ClaimedWork(
                    work.getId(),
                    token,
                    work.getWorkType(),
                    work.getResourceId(),
                    work.getTenant().getId(),
                    work.getBooking() != null ? work.getBooking().getId() : null,
                    nextAttemptCount,
                    work.getMaxAttempts()
            ));
        }
        return claimed;
    }

    @Transactional
    public void completeIfTokenMatches(UUID workId, UUID claimToken) {
        ReconciliationWork work = workRepository.findByIdForUpdate(workId).orElse(null);
        if (work == null || !claimToken.equals(work.getClaimToken())) {
            return;
        }
        Instant now = Instant.now();
        work.setStatus(ReconciliationWorkStatus.RESOLVED);
        work.setResolvedAt(now);
        work.setClaimToken(null);
        work.setLeaseOwner(null);
        work.setLeaseExpiresAt(null);
        work.setLastErrorCode(null);
        work.setLastErrorMessage(null);
        work.setUpdatedAt(now);
        workRepository.save(work);
    }

    @Transactional
    public void handleRetryOrExhaustion(
            UUID workId,
            UUID claimToken,
            String errorCode,
            String errorMessage,
            boolean permanentFailure) {

        ReconciliationWork work = workRepository.findByIdForUpdate(workId).orElse(null);
        if (work == null || !claimToken.equals(work.getClaimToken())) {
            return;
        }

        Instant now = Instant.now();
        work.setClaimToken(null);
        work.setLeaseOwner(null);
        work.setLeaseExpiresAt(null);
        work.setLastErrorCode(truncate(errorCode, 100));
        work.setLastErrorMessage(truncate(errorMessage, 1000));
        work.setUpdatedAt(now);

        if (permanentFailure || work.getAttemptCount() >= work.getMaxAttempts()) {
            work.setStatus(ReconciliationWorkStatus.MANUAL_REVIEW);
            workRepository.save(work);
            openManualReviewCase(work, permanentFailure, errorCode, errorMessage);
        } else {
            work.setStatus(ReconciliationWorkStatus.PENDING);
            work.setNextAttemptAt(retryPolicy.computeNextAttemptAt(now, work.getAttemptCount()));
            workRepository.save(work);
        }
    }

    @Transactional
    public void reopenForRetry(UUID workId, UUID actorUserId, String reason) {
        ReconciliationWork work = workRepository.findByIdForUpdate(workId).orElse(null);
        if (work == null || work.getStatus() != ReconciliationWorkStatus.MANUAL_REVIEW) {
            return;
        }
        Instant now = Instant.now();
        work.setStatus(ReconciliationWorkStatus.PENDING);
        work.setAttemptCount(0);
        work.setNextAttemptAt(now);
        work.setClaimToken(null);
        work.setLeaseOwner(null);
        work.setLeaseExpiresAt(null);
        work.setLastErrorMessage(truncate(reason, 500));
        work.setUpdatedAt(now);
        workRepository.save(work);
    }

    private void openManualReviewCase(
            ReconciliationWork work,
            boolean permanentFailure,
            String errorCode,
            String errorMessage) {

        PaymentAttempt attempt = null;
        PaymentRecord paymentRecord = null;
        Refund refund = null;
        WebhookEvent webhookEvent = null;
        ReconciliationCaseType caseType;

        switch (work.getWorkType()) {
            case PAYMENT_ATTEMPT_RECOVERY -> {
                attempt = attemptRepository.findById(work.getResourceId()).orElse(null);
                caseType = ReconciliationCaseType.AMBIGUOUS_ORDER;
            }
            case WEBHOOK_RETRY -> {
                webhookEvent = webhookEventRepository.findById(work.getResourceId()).orElse(null);
                caseType = ReconciliationCaseType.RETRY_EXHAUSTED;
            }
            case REFUND_DISPATCH, REFUND_RECONCILIATION -> {
                refund = refundRepository.findById(work.getResourceId()).orElse(null);
                paymentRecord = refund != null ? refund.getPaymentRecord() : null;
                caseType = permanentFailure
                        ? ReconciliationCaseType.AMBIGUOUS_REFUND
                        : ReconciliationCaseType.RETRY_EXHAUSTED;
            }
            case COMPENSATION_EXECUTION -> {
                PaymentCompensation comp = compensationRepository.findById(work.getResourceId()).orElse(null);
                paymentRecord = comp != null ? comp.getPaymentRecord() : null;
                attempt = comp != null ? comp.getPaymentAttempt() : null;
                refund = comp != null ? comp.getRefund() : null;
                caseType = ReconciliationCaseType.PAYMENT_DISCREPANCY;
            }
            default -> caseType = ReconciliationCaseType.RETRY_EXHAUSTED;
        }

        String sanitized = (permanentFailure ? "Permanent failure" : "Exhausted " + work.getAttemptCount() + " attempts")
                + (errorCode != null ? " [" + errorCode + "]" : "")
                + (errorMessage != null ? ": " + truncate(errorMessage, 350) : "");

        queueService.openOrUpdateCase(
                caseType,
                work.getTenant(),
                work.getBooking(),
                attempt,
                paymentRecord,
                refund,
                webhookEvent,
                work,
                sanitized
        );
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
