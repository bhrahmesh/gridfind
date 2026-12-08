package com.grydfynd.financial.posting;

import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.ledger.entity.FinancialPostingEvent;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;

@Service
public class FinancialPostingWorker {

    private static final Logger log = LoggerFactory.getLogger(FinancialPostingWorker.class);

    private final TransactionTemplate txTemplate;
    private final FinancialPostingEventRepository eventRepository;
    private final FinancialEventProcessor eventProcessor;
    private final FinancialProperties properties;
    private final FinancialAuditService auditService;
    private final String workerId = "fin-post-" + UUID.randomUUID().toString().substring(0, 6);

    public FinancialPostingWorker(
            PlatformTransactionManager transactionManager,
            FinancialPostingEventRepository eventRepository,
            FinancialEventProcessor eventProcessor,
            FinancialProperties properties,
            FinancialAuditService auditService) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.txTemplate.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.eventRepository = eventRepository;
        this.eventProcessor = eventProcessor;
        this.properties = properties;
        this.auditService = auditService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPostingEnqueued(FinancialPostingService.FinancialPostingEnqueuedEvent ev) {
        try {
            processSingleEvent(ev.eventId());
        } catch (Exception ex) {
            log.warn("Post-commit financial posting failed for event {}: {}", ev.eventId(), ex.getMessage());
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        try {
            processBatch();
        } catch (Exception ex) {
            log.warn("Startup financial posting recovery error: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${grydfynd.financial.worker-interval-ms:30000}")
    public void scheduledCycle() {
        processBatch();
    }

    public int processBatch() {
        Instant now = Instant.now();
        List<UUID> claimedIds = txTemplate.execute(status -> {
            List<UUID> ids = eventRepository.findClaimableIdsForUpdate(now, Math.max(1, properties.getPostingBatchSize()));
            List<UUID> claimed = new ArrayList<>(ids.size());
            for (UUID id : ids) {
                eventRepository.findByIdForUpdate(id).ifPresent(ev -> {
                    ev.setStatus(FinancialPostingStatus.PROCESSING);
                    ev.setAttemptCount(ev.getAttemptCount() + 1);
                    ev.setLeaseOwner(workerId);
                    ev.setClaimToken(UUID.randomUUID());
                    ev.setLeaseExpiresAt(now.plusSeconds(Math.max(15, properties.getPostingLeaseSeconds())));
                    ev.setUpdatedAt(now);
                    eventRepository.save(ev);
                    claimed.add(ev.getId());
                });
            }
            return claimed;
        });

        if (claimedIds == null || claimedIds.isEmpty()) {
            return 0;
        }
        int processed = 0;
        for (UUID id : claimedIds) {
            if (executeClaimed(id, null)) {
                processed++;
            }
        }
        return processed;
    }

    public boolean processSingleEvent(UUID eventId) {
        Instant now = Instant.now();
        UUID claimToken = txTemplate.execute(status -> {
            Optional<FinancialPostingEvent> opt = eventRepository.findByIdForUpdate(eventId);
            if (opt.isEmpty()) return null;
            FinancialPostingEvent ev = opt.get();
            if (ev.getStatus() == FinancialPostingStatus.POSTED || ev.getStatus() == FinancialPostingStatus.NOOP) {
                return null;
            }
            if (ev.getStatus() == FinancialPostingStatus.PROCESSING
                    && ev.getLeaseExpiresAt() != null
                    && ev.getLeaseExpiresAt().isAfter(now)) {
                return null;
            }
            UUID token = UUID.randomUUID();
            ev.setStatus(FinancialPostingStatus.PROCESSING);
            ev.setAttemptCount(ev.getAttemptCount() + 1);
            ev.setLeaseOwner(workerId);
            ev.setClaimToken(token);
            ev.setLeaseExpiresAt(now.plusSeconds(Math.max(15, properties.getPostingLeaseSeconds())));
            ev.setUpdatedAt(now);
            eventRepository.save(ev);
            return token;
        });

        if (claimToken == null) {
            return false;
        }
        return executeClaimed(eventId, claimToken);
    }

    private boolean executeClaimed(UUID eventId, UUID expectedToken) {
        try {
            txTemplate.executeWithoutResult(status -> {
                FinancialPostingEvent ev = eventRepository.findByIdForUpdate(eventId).orElseThrow();
                if (expectedToken != null && !expectedToken.equals(ev.getClaimToken())) {
                    return; // Stale worker fenced cleanly
                }
                if (ev.getStatus() == FinancialPostingStatus.POSTED || ev.getStatus() == FinancialPostingStatus.NOOP) {
                    return;
                }
                FinancialEventProcessor.ProcessingOutcome out = eventProcessor.process(ev.getEventType(), ev.getSourceId(), false);
                Instant done = Instant.now();
                ev.setStatus(out.postedTransaction() ? FinancialPostingStatus.POSTED : FinancialPostingStatus.NOOP);
                ev.setLedgerTransactionId(out.ledgerTransactionId());
                ev.setPostedAt(done);
                ev.setLastErrorCode(null);
                ev.setLastErrorMessage(null);
                ev.setClaimToken(null);
                ev.setLeaseOwner(null);
                ev.setLeaseExpiresAt(null);
                ev.setUpdatedAt(done);
                eventRepository.save(ev);
            });
            return true;
        } catch (Exception ex) {
            txTemplate.executeWithoutResult(status -> {
                FinancialPostingEvent ev = eventRepository.findByIdForUpdate(eventId).orElse(null);
                if (ev == null) return;
                if (expectedToken != null && ev.getClaimToken() != null && !expectedToken.equals(ev.getClaimToken())) {
                    return;
                }
                Instant now = Instant.now();
                boolean exhausted = ev.getAttemptCount() >= ev.getMaxAttempts();
                ev.setStatus(exhausted ? FinancialPostingStatus.MANUAL_REVIEW : FinancialPostingStatus.FAILED);
                ev.setNextAttemptAt(now.plusSeconds(Math.min(900L, 15L * Math.max(1, ev.getAttemptCount()))));
                ev.setLastErrorCode(ex.getClass().getSimpleName());
                ev.setLastErrorMessage(ex.getMessage());
                ev.setClaimToken(null);
                ev.setLeaseOwner(null);
                ev.setLeaseExpiresAt(null);
                ev.setUpdatedAt(now);
                eventRepository.save(ev);

                auditService.record(
                        ev.getTenant(),
                        "FINANCIAL_POSTING_EVENT",
                        ev.getId(),
                        "FINANCIAL_POSTING_FAILED",
                        null,
                        ActorType.SYSTEM,
                        null,
                        null,
                        Map.of("eventType", ev.getEventType().name(), "error", ex.getMessage() != null ? ex.getMessage() : ""),
                        ev.getCorrelationId()
                );
            });
            return false;
        }
    }
}
