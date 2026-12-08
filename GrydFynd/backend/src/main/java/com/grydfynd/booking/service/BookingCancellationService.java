package com.grydfynd.booking.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.enums.CancellationReasonCode;
import com.grydfynd.booking.exception.InvalidBookingStateException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.service.RefundEligibilityService;
import com.grydfynd.payment.service.RefundOrchestrationService;
import com.grydfynd.tenant.service.TenantAccessService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Handles booking cancellation across all channels (customer self-service and owner/manager operations),
 * unlocking paid-booking cancellation with policy-snapshot evaluation, slot release, and post-commit
 * non-blocking gateway refund dispatch.
 */
@Service
public class BookingCancellationService {

    private static final Logger log = LoggerFactory.getLogger(BookingCancellationService.class);

    private final TransactionTemplate txTemplate;
    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final UserRepository userRepository;
    private final TenantAccessService tenantAccessService;
    private final CancellationPolicyService cancellationPolicyService;
    private final RefundEligibilityService refundEligibilityService;
    private final RefundOrchestrationService refundOrchestrationService;
    private final ApplicationEventPublisher eventPublisher;

    public BookingCancellationService(
            PlatformTransactionManager transactionManager,
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            PaymentRecordRepository paymentRecordRepository,
            PaymentAttemptRepository paymentAttemptRepository,
            ReservationAuditEventRepository auditRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            CancellationPolicyService cancellationPolicyService,
            RefundEligibilityService refundEligibilityService,
            RefundOrchestrationService refundOrchestrationService,
            ApplicationEventPublisher eventPublisher) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.auditRepository = auditRepository;
        this.userRepository = userRepository;
        this.tenantAccessService = tenantAccessService;
        this.cancellationPolicyService = cancellationPolicyService;
        this.refundEligibilityService = refundEligibilityService;
        this.refundOrchestrationService = refundOrchestrationService;
        this.eventPublisher = eventPublisher;
    }

    private record CommittedCancellation(
            UUID bookingId,
            List<UUID> gatewayRefundIdsToDispatch,
            ActorType actorType
    ) {}

    @Transactional(readOnly = true)
    public RefundEligibilityService.RefundCalculationResult previewCustomerCancellation(
            UUID bookingId,
            UUID actorUserId,
            CancellationReasonCode reasonCode) {

        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(actorUserId)) {
            throw new AccessDeniedException("Access denied: This booking does not belong to you.");
        }
        CancellationReasonCode effectiveCode = reasonCode != null ? reasonCode : CancellationReasonCode.CUSTOMER_REQUESTED;
        return refundEligibilityService.evaluateCancellationEligibility(booking, true, effectiveCode, Instant.now());
    }

    @Transactional(readOnly = true)
    public RefundEligibilityService.RefundCalculationResult previewTenantCancellation(
            UUID tenantId,
            UUID reservationId,
            UUID actorUserId,
            CancellationReasonCode reasonCode) {

        tenantAccessService.requireRefundReadAccess(actorUserId, tenantId);
        BookingDetails booking = bookingDetailsRepository.findByReservationId(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking details not found for reservation: " + reservationId));
        if (!booking.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Reservation does not belong to this tenant.");
        }
        CancellationReasonCode effectiveCode = reasonCode != null ? reasonCode : CancellationReasonCode.VENUE_REQUESTED;
        return refundEligibilityService.evaluateCancellationEligibility(booking, false, effectiveCode, Instant.now());
    }

    /**
     * Backward-compatible customer-initiated cancellation.
     */
    public BookingDetails cancelBooking(UUID bookingId, UUID actorUserId, String reason) {
        return cancelBooking(bookingId, actorUserId, reason, CancellationReasonCode.CUSTOMER_REQUESTED, null, null);
    }

    public BookingDetails cancelBooking(
            UUID bookingId,
            UUID actorUserId,
            String reason,
            CancellationReasonCode reasonCode,
            Integer expectedRefundPaise,
            String idempotencyKey) {

        CommittedCancellation result = txTemplate.execute(status -> {
            BookingDetails lookup = bookingDetailsRepository.findById(bookingId)
                    .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

            if (lookup.getCustomer() == null || !lookup.getCustomer().getId().equals(actorUserId)) {
                throw new SecurityException("Access denied: This booking does not belong to you.");
            }

            InventoryReservation reservation = reservationRepository.findByIdForUpdate(lookup.getReservation().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

            User actorUser = userRepository.getReferenceById(actorUserId);
            CancellationReasonCode effectiveReason = CancellationReasonCode.CUSTOMER_REQUESTED;
            return performCancellationInTx(
                    lookup.getId(),
                    reservation,
                    actorUser,
                    ActorType.USER,
                    true,
                    effectiveReason,
                    reason,
                    null,
                    "Customer-initiated cancellation",
                    expectedRefundPaise,
                    idempotencyKey
            );
        });

        dispatchGatewayRefundsOutsideTx(result, actorUserId);
        return bookingDetailsRepository.findByIdWithFullDetails(result.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }

    /**
     * Backward-compatible Owner/Manager-initiated cancellation from Unified Calendar / POS.
     */
    public BookingDetails cancelReservationByTenantActor(
            UUID tenantId, UUID reservationId, UUID actorUserId, String reason, String operationalNotes) {
        return cancelReservationByTenantActor(
                tenantId,
                reservationId,
                actorUserId,
                reason,
                operationalNotes,
                CancellationReasonCode.VENUE_REQUESTED,
                null,
                null
        );
    }

    public BookingDetails cancelReservationByTenantActor(
            UUID tenantId,
            UUID reservationId,
            UUID actorUserId,
            String reason,
            String operationalNotes,
            CancellationReasonCode reasonCode,
            Integer expectedRefundPaise,
            String idempotencyKey) {

        CommittedCancellation result = txTemplate.execute(status -> {
            TenantAccessService.AccessContext access =
                    tenantAccessService.requireOperationalMutationAccess(actorUserId, tenantId);

            InventoryReservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));

            if (!reservation.getTenant().getId().equals(tenantId)) {
                throw new AccessDeniedException("Access denied: Reservation does not belong to this tenant.");
            }

            if (reservation.getReservationStatus() == ReservationStatus.MAINTENANCE) {
                throw new InvalidBookingStateException(
                        "Maintenance blocks cannot be cancelled via booking cancellation. Release the maintenance block instead.");
            }

            BookingDetails lookup = bookingDetailsRepository.findByReservationId(reservationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Booking details not found for reservation: " + reservationId));

            CancellationReasonCode effectiveReason = reasonCode != null ? reasonCode : CancellationReasonCode.VENUE_REQUESTED;
            return performCancellationInTx(
                    lookup.getId(),
                    reservation,
                    access.user(),
                    ActorType.USER,
                    false,
                    effectiveReason,
                    reason,
                    operationalNotes,
                    "Owner-initiated cancellation",
                    expectedRefundPaise,
                    idempotencyKey
            );
        });

        dispatchGatewayRefundsOutsideTx(result, actorUserId);
        return bookingDetailsRepository.findByIdWithFullDetails(result.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }

    private CommittedCancellation performCancellationInTx(
            UUID bookingId,
            InventoryReservation reservation,
            User actorUser,
            ActorType actorType,
            boolean customerInitiated,
            CancellationReasonCode reasonCode,
            String reason,
            String operationalNotes,
            String defaultAuditReason,
            Integer expectedRefundPaise,
            String idempotencyKey) {

        // Canonical lock ordering: inventory_reservations (already held) -> booking_details -> payment_records (id ASC)
        BookingDetails booking = bookingDetailsRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking details not found: " + bookingId));
        List<PaymentRecord> lockedRecords = paymentRecordRepository.findAllByBookingIdForUpdateOrderByIdAsc(booking.getId());

        ReservationStatus currentStatus = reservation.getReservationStatus();

        if (currentStatus == ReservationStatus.CANCELLED) {
            throw new InvalidBookingStateException("Booking is already cancelled.");
        }
        if (currentStatus == ReservationStatus.EXPIRED) {
            throw new InvalidBookingStateException("Booking hold has expired and cannot be cancelled.");
        }
        if (currentStatus != ReservationStatus.HELD
                && currentStatus != ReservationStatus.PAYMENT_PENDING
                && currentStatus != ReservationStatus.CONFIRMED) {
            throw new InvalidBookingStateException("Cannot cancel booking in state: " + currentStatus);
        }

        Instant now = Instant.now();
        CancellationPolicyService.EffectivePolicy policy = cancellationPolicyService.resolveEffectivePolicy(booking);
        RefundEligibilityService.RefundCalculationResult calc = refundEligibilityService.computeCalculation(
                booking,
                lockedRecords,
                policy,
                customerInitiated,
                reasonCode,
                now,
                null
        );

        if (!calc.allowed()) {
            throw new InvalidBookingStateException(calc.disallowReason());
        }
        if (expectedRefundPaise != null && expectedRefundPaise != calc.calculatedRefundPaise()) {
            throw new InvalidBookingStateException(
                    "Refund eligibility changed (expected " + expectedRefundPaise + " paise, current "
                            + calc.calculatedRefundPaise() + " paise). Please review updated cancellation preview.");
        }

        // Transition reservation to CANCELLED (releases GiST slot immediately)
        reservation.setReservationStatus(ReservationStatus.CANCELLED);
        reservation.setExpiresAt(null);
        reservation.setPaymentDeadlineAt(null);
        if (operationalNotes != null && !operationalNotes.isBlank()) {
            reservation.setNotes(operationalNotes.trim());
        }
        reservation.setUpdatedAt(now);
        reservationRepository.save(reservation);

        // Cancel any unresolved online payment attempts
        paymentAttemptRepository.findAllByBookingIdOrderByCreatedAtDesc(booking.getId())
                .stream()
                .filter(pa -> !pa.getStatus().isTerminal())
                .forEach(pa -> {
                    pa.setStatus(PaymentAttemptStatus.CANCELLED);
                    pa.setNextRecoveryAt(null);
                    pa.setUpdatedAt(now);
                    paymentAttemptRepository.save(pa);
                });

        String cleanReason = (reason != null && !reason.isBlank()) ? reason.trim() : null;
        booking.setCancelledAt(now);
        booking.setCancellationReason(cleanReason);
        booking.setCancellationReasonCode(reasonCode);
        booking.setCancelledByUser(actorUser);
        booking.setUpdatedAt(now);
        BookingDetails saved = bookingDetailsRepository.save(booking);

        String effectiveIdemKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : "CXL-" + saved.getId() + "-" + currentStatus.name();

        RefundOrchestrationService.CancellationRefundCreationResult refundCreation =
                refundOrchestrationService.createCancellationRefundsForLockedBooking(
                        saved,
                        lockedRecords,
                        calc,
                        reasonCode,
                        cleanReason != null ? cleanReason : defaultAuditReason,
                        actorUser,
                        actorType,
                        effectiveIdemKey
                );

        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(currentStatus.name());
        event.setNewStatus(ReservationStatus.CANCELLED.name());
        event.setActorUser(actorUser);
        event.setActorType(actorType);
        String auditReason = (cleanReason != null ? cleanReason : defaultAuditReason)
                + " [" + reasonCode.name() + ", refund=" + calc.calculatedRefundPaise() + " paise]";
        if (operationalNotes != null && !operationalNotes.isBlank()) {
            auditReason = auditReason + " | Notes: " + operationalNotes.trim();
        }
        event.setReason(auditReason);
        auditRepository.save(event);

        CalendarChangeType changeType = (currentStatus == ReservationStatus.HELD
                || currentStatus == ReservationStatus.PAYMENT_PENDING)
                ? CalendarChangeType.HOLD_CANCELLED
                : CalendarChangeType.BOOKING_CANCELLED;
        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                changeType,
                reservation.getTenant().getId(),
                reservation.getGround().getVenue().getId(),
                reservation.getGround().getId(),
                reservation.getId(),
                reservation.getStartTime(),
                reservation.getEndTime()
        ));

        List<UUID> gatewayRefundIds = refundCreation.createdRefunds().stream()
                .filter(r -> r.getVerificationType() == PaymentVerificationType.GATEWAY_VERIFIED
                        || r.getVerificationType() == PaymentVerificationType.SIMULATED_DEV)
                .map(Refund::getId)
                .toList();

        log.info("Booking cancelled [bookingId={}, reservationId={}, prevStatus={}, paidPaise={}, refundPaise={}, refundsCount={}]",
                saved.getId(), reservation.getId(), currentStatus, calc.validCollectedPaise(),
                calc.calculatedRefundPaise(), refundCreation.createdRefunds().size());

        return new CommittedCancellation(saved.getId(), gatewayRefundIds, actorType);
    }

    private void dispatchGatewayRefundsOutsideTx(CommittedCancellation committed, UUID actorUserId) {
        if (committed == null || committed.gatewayRefundIdsToDispatch().isEmpty()) {
            return;
        }
        for (UUID refundId : committed.gatewayRefundIdsToDispatch()) {
            try {
                refundOrchestrationService.dispatchRefund(refundId, actorUserId, committed.actorType(), false);
            } catch (Exception ex) {
                // Cancellation and durable REFUND_DISPATCH work item remain committed cleanly
                log.warn("Post-cancellation gateway refund dispatch deferred to worker [refundId={}]: {}",
                        refundId, ex.getMessage());
            }
        }
    }
}
