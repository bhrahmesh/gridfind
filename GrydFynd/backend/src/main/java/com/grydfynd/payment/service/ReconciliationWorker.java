package com.grydfynd.payment.service;

import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.entity.PaymentCompensation;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.entity.WebhookEvent;
import com.grydfynd.payment.enums.CompensationStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.enums.WebhookEventStatus;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import com.grydfynd.payment.repository.RefundRepository;
import com.grydfynd.payment.repository.WebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.util.List;
import java.util.UUID;

/**
 * Durable reconciliation worker processing queued work items across multiple domains:
 * PAYMENT_ATTEMPT_RECOVERY, WEBHOOK_RETRY, REFUND_DISPATCH, REFUND_RECONCILIATION, COMPENSATION_EXECUTION.
 */
@Service
public class ReconciliationWorker {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationWorker.class);

    private final ReconciliationClaimService claimService;
    private final ReconciliationRetryPolicy retryPolicy;
    private final PaymentRecoveryScheduler recoveryScheduler;
    private final WebhookProcessingService webhookProcessingService;
    private final RefundOrchestrationService refundOrchestrationService;
    private final PaymentCompensationService compensationService;
    private final PaymentAttemptRepository attemptRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final RefundRepository refundRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final PaymentProperties properties;
    private final String workerId;

    public ReconciliationWorker(
            ReconciliationClaimService claimService,
            ReconciliationRetryPolicy retryPolicy,
            PaymentRecoveryScheduler recoveryScheduler,
            WebhookProcessingService webhookProcessingService,
            RefundOrchestrationService refundOrchestrationService,
            PaymentCompensationService compensationService,
            PaymentAttemptRepository attemptRepository,
            WebhookEventRepository webhookEventRepository,
            RefundRepository refundRepository,
            PaymentCompensationRepository compensationRepository,
            PaymentProperties properties) {
        this.claimService = claimService;
        this.retryPolicy = retryPolicy;
        this.recoveryScheduler = recoveryScheduler;
        this.webhookProcessingService = webhookProcessingService;
        this.refundOrchestrationService = refundOrchestrationService;
        this.compensationService = compensationService;
        this.attemptRepository = attemptRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.refundRepository = refundRepository;
        this.compensationRepository = compensationRepository;
        this.properties = properties;
        this.workerId = resolveWorkerId();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void runOnStartup() {
        try {
            processBatch();
        } catch (Exception ex) {
            log.warn("Startup reconciliation pass encountered non-fatal error: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${grydfynd.payment.unresolved-recovery-interval-ms:30000}")
    public void runScheduledCycle() {
        processBatch();
    }

    public int processBatch() {
        int batchSize = Math.max(1, properties.getReconciliationBatchSize());
        List<ReconciliationClaimService.ClaimedWork> batch = claimService.claimBatch(workerId, batchSize);
        int processed = 0;

        for (ReconciliationClaimService.ClaimedWork work : batch) {
            try {
                executeWorkItem(work);
                processed++;
            } catch (Exception ex) {
                boolean permanent = retryPolicy.isPermanentNonRetryable(ex);
                log.warn("Reconciliation work failure [workId={}, type={}, attempt={}/{}, permanent={}, error={}]",
                        work.workId(), work.workType(), work.attemptCount(), work.maxAttempts(), permanent, ex.getMessage());
                claimService.handleRetryOrExhaustion(
                        work.workId(),
                        work.claimToken(),
                        ex.getClass().getSimpleName(),
                        ex.getMessage(),
                        permanent
                );
            }
        }
        return processed;
    }

    private void executeWorkItem(ReconciliationClaimService.ClaimedWork work) {
        switch (work.workType()) {
            case PAYMENT_ATTEMPT_RECOVERY -> handlePaymentAttemptRecovery(work);
            case WEBHOOK_RETRY -> handleWebhookRetry(work);
            case REFUND_DISPATCH, REFUND_RECONCILIATION -> handleRefundWork(work);
            case COMPENSATION_EXECUTION -> handleCompensationExecution(work);
        }
    }

    private void handlePaymentAttemptRecovery(ReconciliationClaimService.ClaimedWork work) {
        recoveryScheduler.recoverAttempt(work.resourceId());
        PaymentAttempt attempt = attemptRepository.findById(work.resourceId()).orElse(null);
        if (attempt == null || attempt.getStatus().isTerminal()) {
            claimService.completeIfTokenMatches(work.workId(), work.claimToken());
        } else {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    "ATTEMPT_STILL_UNRESOLVED",
                    "PaymentAttempt remains " + attempt.getStatus(),
                    false
            );
        }
    }

    private void handleWebhookRetry(ReconciliationClaimService.ClaimedWork work) {
        webhookProcessingService.processEvent(work.resourceId());
        WebhookEvent evt = webhookEventRepository.findById(work.resourceId()).orElse(null);
        if (evt == null || evt.getStatus() == WebhookEventStatus.PROCESSED || evt.getStatus() == WebhookEventStatus.IGNORED) {
            claimService.completeIfTokenMatches(work.workId(), work.claimToken());
        } else if (evt.getStatus() == WebhookEventStatus.DEAD_LETTER) {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    "WEBHOOK_DEAD_LETTER",
                    evt.getLastError(),
                    true
            );
        } else {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    "WEBHOOK_RETRY_PENDING",
                    evt.getLastError(),
                    false
            );
        }
    }

    private void handleRefundWork(ReconciliationClaimService.ClaimedWork work) {
        Refund refund = refundOrchestrationService.dispatchRefund(
                work.resourceId(),
                null,
                ActorType.SCHEDULER,
                true
        );
        if (refund.getRefundStatus() == RefundStatus.PROCESSED || refund.getRefundStatus() == RefundStatus.FAILED) {
            claimService.completeIfTokenMatches(work.workId(), work.claimToken());
        } else if (refund.getRefundStatus() == RefundStatus.PROCESSING) {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    "GATEWAY_REFUND_PENDING",
                    "Refund still pending confirmation at gateway",
                    false
            );
        } else {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    "REFUND_RECONCILIATION_REQUIRED",
                    refund.getFailureReason() != null ? refund.getFailureReason() : "Awaiting gateway refund settlement",
                    false
            );
        }
    }

    private void handleCompensationExecution(ReconciliationClaimService.ClaimedWork work) {
        Refund refund = compensationService.executeCompensation(work.resourceId(), null, true);
        PaymentCompensation comp = compensationRepository.findById(work.resourceId()).orElse(null);
        if (comp == null || comp.getStatus() == CompensationStatus.COMPLETED
                || (refund != null && (refund.getRefundStatus() == RefundStatus.PROCESSED
                        || refund.getRefundStatus() == RefundStatus.REQUESTED))) {
            // If gateway refund already PROCESSED or offline REFUND awaiting manual payout, mark COMPENSATION_EXECUTION work complete
            // (gateway PROCESSING/RECONCILIATION_REQUIRED continues via REFUND_RECONCILIATION queue)
            claimService.completeIfTokenMatches(work.workId(), work.claimToken());
        } else if (refund != null && refund.getRefundStatus() == RefundStatus.FAILED) {
            claimService.handleRetryOrExhaustion(
                    work.workId(),
                    work.claimToken(),
                    refund.getFailureCode(),
                    refund.getFailureReason(),
                    true
            );
        } else {
            claimService.completeIfTokenMatches(work.workId(), work.claimToken());
        }
    }

    private static String resolveWorkerId() {
        try {
            return InetAddress.getLocalHost().getHostName() + "-" + UUID.randomUUID().toString().substring(0, 6);
        } catch (Exception ex) {
            return "worker-" + UUID.randomUUID().toString().substring(0, 8);
        }
    }
}
