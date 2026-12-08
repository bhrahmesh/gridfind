package com.grydfynd.booking.service;

import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
import com.grydfynd.payment.gateway.GatewayPaymentDetails;
import com.grydfynd.payment.gateway.GatewayPaymentStatus;
import com.grydfynd.payment.gateway.PaymentGateway;
import com.grydfynd.payment.gateway.PaymentGatewayRegistry;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.service.PaymentOrchestrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Batch-expires stale HELD and bounded-deadline PAYMENT_PENDING reservations.
 *
 * <p>Gateway verification calls strictly occur outside PostgreSQL transactions
 * holding inventory row locks. Any extension of PAYMENT_PENDING is strictly bounded by
 * {@code originalExpiresAt + maxPaymentPendingExtensionMinutes} (default 10 + 5 = 15 minutes max).
 * Unresolved financial attempts are preserved for PaymentRecoveryScheduler reconciliation
 * even after inventory is released.
 */
@Service
public class ReservationExpiryService {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryService.class);

    private static final List<PaymentAttemptStatus> ACTIVE_OR_AMBIGUOUS_STATUSES = List.of(
            PaymentAttemptStatus.CREATED,
            PaymentAttemptStatus.ORDER_CREATED,
            PaymentAttemptStatus.PENDING,
            PaymentAttemptStatus.AUTHORIZED,
            PaymentAttemptStatus.AMBIGUOUS
    );

    @Value("${grydfynd.booking.expiry-batch-size:50}")
    private int batchSize;

    @Value("${grydfynd.booking.hold-duration-minutes:10}")
    private int holdDurationMinutes;

    private final TransactionTemplate txTemplate;
    private final InventoryReservationRepository reservationRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentOrchestrationService orchestrationService;
    private final PaymentProperties paymentProperties;
    private final ApplicationEventPublisher eventPublisher;

    public ReservationExpiryService(
            PlatformTransactionManager transactionManager,
            InventoryReservationRepository reservationRepository,
            ReservationAuditEventRepository auditRepository,
            PaymentAttemptRepository attemptRepository,
            PaymentGatewayRegistry gatewayRegistry,
            PaymentOrchestrationService orchestrationService,
            PaymentProperties paymentProperties,
            ApplicationEventPublisher eventPublisher) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.reservationRepository = reservationRepository;
        this.auditRepository = auditRepository;
        this.attemptRepository = attemptRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.orchestrationService = orchestrationService;
        this.paymentProperties = paymentProperties;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Expires stale HELD reservations and reconciles/expires bounded PAYMENT_PENDING reservations.
     * @return count of reservations transitioned to EXPIRED in this sweep
     */
    public int expireStaleHolds() {
        int expiredHolds = expireHeldBatch();
        int expiredPending = processExpiredPaymentPendingBatch();
        int total = expiredHolds + expiredPending;
        if (total > 0) {
            log.info("Expiry sweep completed [heldExpired={}, paymentPendingExpired={}]",
                    expiredHolds, expiredPending);
        }
        return total;
    }

    private int expireHeldBatch() {
        Integer result = txTemplate.execute(status -> {
            Instant now = Instant.now();
            List<InventoryReservation> stale = reservationRepository.findExpiredHolds(now, batchSize);
            int count = 0;
            for (InventoryReservation res : stale) {
                InventoryReservation locked = reservationRepository.findByIdForUpdate(res.getId()).orElse(null);
                if (locked == null || locked.getReservationStatus() != ReservationStatus.HELD) {
                    continue;
                }
                Instant authoritativeNow = Instant.now();
                if (locked.getExpiresAt() == null || !authoritativeNow.isAfter(locked.getExpiresAt())) {
                    continue;
                }
                expireReservationRow(locked, ReservationStatus.HELD, authoritativeNow, "Scheduled hold expiry");
                count++;
            }
            return count;
        });
        return result != null ? result : 0;
    }

    private int processExpiredPaymentPendingBatch() {
        Instant queryNow = Instant.now();
        List<UUID> candidateIds = reservationRepository.findExpiredPaymentPendingIds(queryNow, batchSize);
        int expiredCount = 0;

        for (UUID reservationId : candidateIds) {
            try {
                if (handleSinglePaymentPendingExpiry(reservationId)) {
                    expiredCount++;
                }
            } catch (Exception ex) {
                log.warn("Failed processing expired PAYMENT_PENDING reservation [reservationId={}]: {}",
                        reservationId, ex.getMessage());
            }
        }
        return expiredCount;
    }

    private boolean handleSinglePaymentPendingExpiry(UUID reservationId) {
        Optional<InventoryReservation> snapshotOpt = reservationRepository.findById(reservationId);
        if (snapshotOpt.isEmpty()) {
            return false;
        }
        InventoryReservation snapshot = snapshotOpt.get();
        if (snapshot.getReservationStatus() != ReservationStatus.PAYMENT_PENDING) {
            return false;
        }

        Optional<PaymentAttempt> attemptOpt = attemptRepository
                .findTopByReservationIdAndStatusInOrderByCreatedAtDesc(reservationId, ACTIVE_OR_AMBIGUOUS_STATUSES);

        GatewayPaymentDetails gatewayCaptured = null;
        boolean gatewayStillPending = false;
        boolean gatewayFailed = false;

        if (attemptOpt.isPresent() && attemptOpt.get().getGatewayOrderId() != null) {
            PaymentAttempt attempt = attemptOpt.get();
            Optional<PaymentGateway> gwOpt = gatewayRegistry.findByName(attempt.getGatewayName())
                    .filter(PaymentGateway::isAvailable);

            if (gwOpt.isPresent()) {
                try {
                    // Gateway check strictly OUTSIDE database locks
                    List<GatewayPaymentDetails> payments = gwOpt.get().fetchOrderPayments(attempt.getGatewayOrderId());
                    gatewayCaptured = payments.stream()
                            .filter(p -> p.status() == GatewayPaymentStatus.CAPTURED
                                    && p.amountPaise() == attempt.getAmountPaise()
                                    && attempt.getCurrency().equalsIgnoreCase(p.currency()))
                            .findFirst()
                            .orElse(null);

                    if (gatewayCaptured == null) {
                        gatewayStillPending = payments.stream()
                                .anyMatch(p -> p.status() == GatewayPaymentStatus.AUTHORIZED
                                        || p.status() == GatewayPaymentStatus.CREATED);
                        gatewayFailed = !payments.isEmpty()
                                && payments.stream().allMatch(p -> p.status() == GatewayPaymentStatus.FAILED);
                    }
                } catch (Exception ex) {
                    // Gateway timeout/unavailability must NEVER hold inventory indefinitely
                    log.warn("Gateway unavailable while checking expired PAYMENT_PENDING [reservationId={}]: {}",
                            reservationId, ex.getMessage());
                }
            }
        }

        if (gatewayCaptured != null && attemptOpt.isPresent()) {
            orchestrationService.recordCapturedPayment(
                    attemptOpt.get().getId(),
                    gatewayCaptured,
                    null,
                    ActorType.SCHEDULER,
                    null,
                    "EXPIRY_GATEWAY_VERIFY"
            );
            // If deadline already elapsed, recordCapturedPayment expired it cleanly + queued compensation
            return reservationRepository.findById(reservationId)
                    .map(r -> r.getReservationStatus() == ReservationStatus.EXPIRED)
                    .orElse(false);
        }

        final boolean stillPending = gatewayStillPending;
        final boolean failedAtGateway = gatewayFailed;

        Boolean expired = txTemplate.execute(status -> {
            InventoryReservation locked = reservationRepository.findByIdForUpdate(reservationId).orElse(null);
            if (locked == null || locked.getReservationStatus() != ReservationStatus.PAYMENT_PENDING) {
                return false;
            }
            Instant now = Instant.now();
            if (locked.getExpiresAt() == null || !now.isAfter(locked.getExpiresAt())) {
                return false;
            }

            Instant baseExpiry = locked.getOriginalExpiresAt() != null
                    ? locked.getOriginalExpiresAt()
                    : locked.getCreatedAt().plusSeconds(holdDurationMinutes * 60L);
            Instant hardMaxDeadline = baseExpiry.plusSeconds(
                    paymentProperties.getMaxPaymentPendingExtensionMinutes() * 60L);

            // Extend only if gateway confirmed AUTHORIZED/CREATED AND still strictly before hardMaxDeadline
            if (stillPending && now.isBefore(hardMaxDeadline)) {
                Instant extended = now.plusSeconds(Math.min(120L, paymentProperties.getMaxPaymentPendingExtensionMinutes() * 60L));
                Instant capped = extended.isAfter(hardMaxDeadline) ? hardMaxDeadline : extended;
                if (capped.isAfter(locked.getExpiresAt())) {
                    locked.setExpiresAt(capped);
                    locked.setPaymentDeadlineAt(capped);
                    locked.setUpdatedAt(now);
                    reservationRepository.save(locked);

                    ReservationAuditEvent extEvent = new ReservationAuditEvent();
                    extEvent.setReservation(locked);
                    extEvent.setPreviousStatus(ReservationStatus.PAYMENT_PENDING.name());
                    extEvent.setNewStatus(ReservationStatus.PAYMENT_PENDING.name());
                    extEvent.setActorType(ActorType.SCHEDULER);
                    extEvent.setReason("Bounded PAYMENT_PENDING deadline extended up to " + capped);
                    auditRepository.save(extEvent);
                    return false;
                }
            }

            // Hard max deadline reached, gateway failed, or gateway unavailable -> release inventory!
            // Unresolved payment attempts stay preserved for PaymentRecoveryScheduler reconciliation.
            String reason = failedAtGateway
                    ? "Payment failed and hold expired"
                    : "Bounded PAYMENT_PENDING deadline reached; inventory released";
            expireReservationRow(locked, ReservationStatus.PAYMENT_PENDING, now, reason);

            attemptOpt.ifPresent(paRef -> attemptRepository.findByIdForUpdate(paRef.getId()).ifPresent(pa -> {
                if (pa.getStatus().isUnresolved()) {
                    pa.setNextRecoveryAt(now.plusSeconds(30));
                    pa.setUpdatedAt(now);
                    attemptRepository.save(pa);
                }
            }));

            return true;
        });

        return Boolean.TRUE.equals(expired);
    }

    private void expireReservationRow(
            InventoryReservation reservation,
            ReservationStatus prevStatus,
            Instant now,
            String reason) {
        reservation.setReservationStatus(ReservationStatus.EXPIRED);
        reservation.setExpiresAt(null);
        reservation.setPaymentDeadlineAt(null);
        reservation.setUpdatedAt(now);
        reservationRepository.save(reservation);

        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(prevStatus.name());
        event.setNewStatus(ReservationStatus.EXPIRED.name());
        event.setActorType(ActorType.SCHEDULER);
        event.setReason(reason);
        auditRepository.save(event);

        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.HOLD_EXPIRED,
                reservation.getTenant().getId(),
                reservation.getGround().getVenue().getId(),
                reservation.getGround().getId(),
                reservation.getId(),
                reservation.getStartTime(),
                reservation.getEndTime()
        ));
    }
}
