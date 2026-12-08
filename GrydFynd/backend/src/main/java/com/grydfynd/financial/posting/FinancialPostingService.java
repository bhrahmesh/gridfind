package com.grydfynd.financial.posting;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.ledger.entity.FinancialPostingEvent;
import com.grydfynd.financial.ledger.enums.FinancialPostingEventType;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable financial outbox entrypoint. Always called inside the originating
 * operational transaction so PostgreSQL commits both payment/refund state and
 * the financial posting obligation atomically.
 */
@Service
public class FinancialPostingService {

    public record FinancialPostingEnqueuedEvent(UUID eventId) {}

    private final FinancialPostingEventRepository eventRepository;
    private final FinancialProperties properties;
    private final FinancialAuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    public FinancialPostingService(
            FinancialPostingEventRepository eventRepository,
            FinancialProperties properties,
            FinancialAuditService auditService,
            ApplicationEventPublisher eventPublisher) {
        this.eventRepository = eventRepository;
        this.properties = properties;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public FinancialPostingEvent enqueueForCapturedPayment(PaymentRecord pr, boolean lateOrUnallocated) {
        if (pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
            throw new IllegalStateException("Cannot enqueue capture posting for non-RECORDED payment.");
        }
        FinancialPostingEventType type;
        if (pr.getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
            type = FinancialPostingEventType.PAYMENT_RECORDED_OFFLINE;
        } else if (lateOrUnallocated || pr.isLateCapture()) {
            type = FinancialPostingEventType.LATE_CAPTURE_UNALLOCATED;
        } else {
            type = FinancialPostingEventType.PAYMENT_CAPTURED_ONLINE;
        }
        return enqueue(type, pr.getId(), "PRIMARY", pr.getTenant(), pr.getBooking(), pr.getCorrelationId());
    }

    @Transactional
    public FinancialPostingEvent enqueueForProcessedRefund(Refund refund) {
        if (refund.getRefundStatus() != RefundStatus.PROCESSED) {
            return null;
        }
        FinancialPostingEventType type = (refund.getVerificationType() == PaymentVerificationType.STAFF_RECORDED)
                ? FinancialPostingEventType.REFUND_PROCESSED_OFFLINE
                : FinancialPostingEventType.REFUND_PROCESSED_GATEWAY;
        return enqueue(type, refund.getId(), "PRIMARY", refund.getTenant(), refund.getBooking(), refund.getCorrelationReference());
    }

    @Transactional
    public FinancialPostingEvent enqueueForPaymentCorrection(PaymentCorrection correction) {
        return enqueue(
                FinancialPostingEventType.PAYMENT_CORRECTION_RECORDED,
                correction.getId(),
                "PRIMARY",
                correction.getTenant(),
                correction.getBooking(),
                correction.getCorrelationId()
        );
    }

    @Transactional
    public FinancialPostingEvent enqueue(
            FinancialPostingEventType eventType,
            UUID sourceId,
            String purpose,
            Tenant tenant,
            BookingDetails booking,
            String correlationId) {

        String cleanPurpose = (purpose != null && !purpose.isBlank()) ? purpose.trim() : "PRIMARY";
        Optional<FinancialPostingEvent> existing =
                eventRepository.findByEventTypeAndSourceIdAndPostingPurpose(eventType, sourceId, cleanPurpose);
        if (existing.isPresent()) {
            return existing.get();
        }

        FinancialPostingEvent event = new FinancialPostingEvent();
        event.setEventType(eventType);
        event.setSourceId(sourceId);
        event.setPostingPurpose(cleanPurpose);
        event.setTenant(tenant);
        event.setBooking(booking);
        event.setStatus(FinancialPostingStatus.PENDING);
        event.setMaxAttempts(Math.max(1, properties.getPostingMaxAttempts()));
        event.setNextAttemptAt(Instant.now());
        event.setCorrelationId(correlationId);
        FinancialPostingEvent saved = eventRepository.saveAndFlush(event);

        eventPublisher.publishEvent(new FinancialPostingEnqueuedEvent(saved.getId()));
        return saved;
    }

    @Transactional
    public FinancialPostingEvent retryFailedEvent(UUID eventId) {
        FinancialPostingEvent ev = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new IllegalArgumentException("Posting event not found: " + eventId));
        if (ev.getStatus() == FinancialPostingStatus.POSTED || ev.getStatus() == FinancialPostingStatus.NOOP) {
            return ev;
        }
        ev.setStatus(FinancialPostingStatus.PENDING);
        ev.setNextAttemptAt(Instant.now());
        ev.setClaimToken(null);
        ev.setLeaseOwner(null);
        ev.setLeaseExpiresAt(null);
        ev.setUpdatedAt(Instant.now());
        FinancialPostingEvent saved = eventRepository.saveAndFlush(ev);

        auditService.record(
                ev.getTenant(),
                "FINANCIAL_POSTING_EVENT",
                ev.getId(),
                "FINANCIAL_POSTING_RETRIED",
                null,
                ActorType.SYSTEM,
                null,
                null,
                Map.of("eventType", ev.getEventType().name(), "sourceId", ev.getSourceId().toString()),
                ev.getCorrelationId()
        );
        eventPublisher.publishEvent(new FinancialPostingEnqueuedEvent(saved.getId()));
        return saved;
    }
}
