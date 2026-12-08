package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.entity.WebhookEvent;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
import com.grydfynd.payment.enums.WebhookEventStatus;
import com.grydfynd.payment.gateway.GatewayPaymentDetails;
import com.grydfynd.payment.gateway.GatewayPaymentStatus;
import com.grydfynd.payment.gateway.PaymentGateway;
import com.grydfynd.payment.gateway.PaymentGatewayRegistry;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.repository.WebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Recovers pending/failed webhook events and unresolved payment attempts
 * (AMBIGUOUS timeouts, AUTHORIZED captures, delayed captures) after transient
 * errors or application restarts without holding PostgreSQL locks across HTTP calls.
 */
@Service
public class PaymentRecoveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentRecoveryScheduler.class);

    private static final List<WebhookEventStatus> PENDING_WEBHOOK_STATUSES =
            List.of(WebhookEventStatus.RECEIVED, WebhookEventStatus.FAILED);

    private static final List<PaymentAttemptStatus> UNRESOLVED_ATTEMPT_STATUSES =
            List.of(
                    PaymentAttemptStatus.CREATED,
                    PaymentAttemptStatus.ORDER_CREATED,
                    PaymentAttemptStatus.PENDING,
                    PaymentAttemptStatus.AUTHORIZED,
                    PaymentAttemptStatus.AMBIGUOUS
            );

    private final TransactionTemplate txTemplate;
    private final PaymentProperties properties;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final WebhookProcessingService webhookProcessingService;
    private final PaymentOrchestrationService orchestrationService;

    public PaymentRecoveryScheduler(
            PlatformTransactionManager transactionManager,
            PaymentProperties properties,
            WebhookEventRepository webhookEventRepository,
            PaymentAttemptRepository attemptRepository,
            BookingDetailsRepository bookingDetailsRepository,
            PaymentGatewayRegistry gatewayRegistry,
            WebhookProcessingService webhookProcessingService,
            PaymentOrchestrationService orchestrationService) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.webhookEventRepository = webhookEventRepository;
        this.attemptRepository = attemptRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.webhookProcessingService = webhookProcessingService;
        this.orchestrationService = orchestrationService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        try {
            recoverPendingWork();
        } catch (Exception ex) {
            log.warn("Startup payment recovery encountered non-fatal error: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${grydfynd.payment.unresolved-recovery-interval-ms:30000}")
    public void scheduledRecovery() {
        recoverPendingWork();
    }

    public int recoverPendingWork() {
        int recoveredCount = 0;
        Instant now = Instant.now();

        List<UUID> webhookIds = webhookEventRepository.findPendingEventIds(PENDING_WEBHOOK_STATUSES, now, 25);
        for (UUID id : webhookIds) {
            try {
                webhookProcessingService.processEvent(id);
                recoveredCount++;
            } catch (Exception ex) {
                log.warn("Webhook recovery error [webhookEventId={}]: {}", id, ex.getMessage());
            }
        }

        List<UUID> attemptIds = attemptRepository.findRecoverableAttemptIds(UNRESOLVED_ATTEMPT_STATUSES, now, 25);
        for (UUID attemptId : attemptIds) {
            try {
                if (recoverAttempt(attemptId)) {
                    recoveredCount++;
                }
            } catch (Exception ex) {
                log.warn("Attempt recovery error [attemptId={}]: {}", attemptId, ex.getMessage());
            }
        }
        return recoveredCount;
    }

    public boolean recoverAttempt(UUID attemptId) {
        Optional<PaymentAttempt> attemptOpt = attemptRepository.findById(attemptId);
        if (attemptOpt.isEmpty()) {
            return false;
        }
        PaymentAttempt attempt = attemptOpt.get();
        if (attempt.getStatus().isTerminal()) {
            return false;
        }

        Instant now = Instant.now();

        // If gateway order ID was never received, close CREATED/AMBIGUOUS attempt after expiry, or defer briefly
        if (attempt.getGatewayOrderId() == null) {
            if (attempt.getExpiresAt() != null && now.isAfter(attempt.getExpiresAt())) {
                txTemplate.executeWithoutResult(status -> attemptRepository.findByIdForUpdate(attemptId).ifPresent(pa -> {
                    if ((pa.getStatus() == PaymentAttemptStatus.CREATED
                            || pa.getStatus() == PaymentAttemptStatus.AMBIGUOUS)
                            && pa.getGatewayOrderId() == null) {
                        pa.setStatus(PaymentAttemptStatus.EXPIRED);
                        pa.setNextRecoveryAt(null);
                        pa.setUpdatedAt(Instant.now());
                        attemptRepository.save(pa);
                    }
                }));
                return true;
            }
            deferRecovery(attemptId, 30);
            return false;
        }

        Optional<PaymentGateway> gatewayOpt = gatewayRegistry.findByName(attempt.getGatewayName())
                .filter(PaymentGateway::isAvailable);
        if (gatewayOpt.isEmpty()) {
            deferRecovery(attemptId, 60);
            return false;
        }
        PaymentGateway gateway = gatewayOpt.get();

        // Gateway call strictly OUTSIDE DB transactions
        List<GatewayPaymentDetails> orderPayments = gateway.fetchOrderPayments(attempt.getGatewayOrderId());

        Optional<GatewayPaymentDetails> capturedOpt = orderPayments.stream()
                .filter(p -> p.status() == GatewayPaymentStatus.CAPTURED)
                .findFirst();

        if (capturedOpt.isPresent()) {
            GatewayPaymentDetails captured = capturedOpt.get();
            if (captured.amountPaise() == attempt.getAmountPaise()
                    && attempt.getCurrency().equalsIgnoreCase(captured.currency())) {
                orchestrationService.recordCapturedPayment(
                        attempt.getId(),
                        captured,
                        null,
                        ActorType.SCHEDULER,
                        null,
                        "RECOVERY_SCHEDULER"
                );
                return true;
            }
        }

        Optional<GatewayPaymentDetails> authorizedOpt = orderPayments.stream()
                .filter(p -> p.status() == GatewayPaymentStatus.AUTHORIZED)
                .findFirst();
        if (authorizedOpt.isPresent()) {
            orchestrationService.recordNonCapturedOutcome(attempt.getId(), authorizedOpt.get(), "Awaiting capture");
            scheduleNextRecovery(attemptId);
            return true;
        }

        // If no captured/authorized payment and all payments failed OR booking is already expired past grace window
        boolean anyFailed = !orderPayments.isEmpty()
                && orderPayments.stream().allMatch(p -> p.status() == GatewayPaymentStatus.FAILED);
        if (anyFailed) {
            orchestrationService.recordNonCapturedOutcome(attempt.getId(), orderPayments.get(0), "Payment failed at gateway");
            return true;
        }

        if (attempt.getRecoveryAttempts() >= 10 && attempt.getExpiresAt() != null
                && now.isAfter(attempt.getExpiresAt().plusSeconds(3600))) {
            txTemplate.executeWithoutResult(status -> attemptRepository.findByIdForUpdate(attemptId).ifPresent(pa -> {
                if (pa.getStatus().isUnresolved()) {
                    pa.setStatus(PaymentAttemptStatus.EXPIRED);
                    pa.setNextRecoveryAt(null);
                    pa.setUpdatedAt(Instant.now());
                    attemptRepository.save(pa);
                }
            }));
            return true;
        }

        scheduleNextRecovery(attemptId);
        return false;
    }

    private void deferRecovery(UUID attemptId, long delaySeconds) {
        txTemplate.executeWithoutResult(status -> attemptRepository.findByIdForUpdate(attemptId).ifPresent(pa -> {
            if (!pa.getStatus().isTerminal()) {
                pa.setNextRecoveryAt(Instant.now().plusSeconds(delaySeconds));
                pa.setUpdatedAt(Instant.now());
                attemptRepository.save(pa);
            }
        }));
    }

    private void scheduleNextRecovery(UUID attemptId) {
        txTemplate.executeWithoutResult(status -> attemptRepository.findByIdForUpdate(attemptId).ifPresent(pa -> {
            if (!pa.getStatus().isTerminal()) {
                int attempts = pa.getRecoveryAttempts() + 1;
                pa.setRecoveryAttempts(attempts);
                long delaySeconds = Math.min(300L, 30L * Math.min(attempts, 10));
                pa.setNextRecoveryAt(Instant.now().plusSeconds(delaySeconds));
                pa.setLastVerifiedAt(Instant.now());
                pa.setUpdatedAt(Instant.now());
                attemptRepository.save(pa);
            }
        }));
    }
}
