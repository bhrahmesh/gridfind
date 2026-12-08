package com.grydfynd.payment.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.IdempotencyRecord;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.exception.InvalidBookingStateException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.IdempotencyRecordRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.booking.service.IdempotencyService;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.posting.FinancialPostingService;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.dto.PaymentRecordResponse;
import com.grydfynd.payment.dto.RecordOfflinePaymentRequest;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Records immutable offline CASH and UPI_OFFLINE payments compatible with M9's
 * future ledger/gateway settlement tables. Never fabricates gateway verification IDs.
 */
@Service
public class OfflinePaymentService {

    private static final String OP_PREFIX = "OFFLINE_PAYMENT:";

    private final PaymentRecordRepository paymentRecordRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final InventoryReservationRepository reservationRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final IdempotencyService idempotencyService;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final TenantAccessService tenantAccessService;
    private final FinancialPostingService financialPostingService;
    private final ApplicationEventPublisher eventPublisher;

    public OfflinePaymentService(
            PaymentRecordRepository paymentRecordRepository,
            BookingDetailsRepository bookingDetailsRepository,
            InventoryReservationRepository reservationRepository,
            ReservationAuditEventRepository auditRepository,
            IdempotencyService idempotencyService,
            IdempotencyRecordRepository idempotencyRecordRepository,
            TenantAccessService tenantAccessService,
            FinancialPostingService financialPostingService,
            ApplicationEventPublisher eventPublisher) {
        this.paymentRecordRepository = paymentRecordRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.reservationRepository = reservationRepository;
        this.auditRepository = auditRepository;
        this.idempotencyService = idempotencyService;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.tenantAccessService = tenantAccessService;
        this.financialPostingService = financialPostingService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Records an initial offline payment inside an active booking-creation transaction.
     * Caller already holds the transaction and newly persisted confirmed booking.
     */
    public PaymentRecord recordInitialPaymentInTransaction(
            BookingDetails booking,
            User actorUser,
            PaymentMethod method,
            int amountPaise,
            String externalTransactionRef,
            String notes,
            String idempotencyKey) {

        validateOfflineMethod(method);
        validatePaymentInputs(booking, amountPaise, "INR", 0);

        PaymentRecord record = buildPaymentRecord(
                booking, actorUser, method, amountPaise, "INR", externalTransactionRef, notes, idempotencyKey
        );
        PaymentRecord saved = paymentRecordRepository.save(record);

        recordPaymentAudit(booking.getReservation(), actorUser, method, amountPaise, saved.getId(), idempotencyKey);
        financialPostingService.enqueueForCapturedPayment(saved, false);
        return saved;
    }

    /**
     * Records a subsequent offline payment against an existing confirmed booking.
     * Enforces consistent lock ordering (inventory_reservations -> booking_details)
     * so concurrent payments cannot exceed the outstanding balance.
     */
    @Transactional
    public UUID recordAdditionalPayment(
            UUID tenantId,
            UUID bookingId,
            UUID actorUserId,
            RecordOfflinePaymentRequest request,
            String idempotencyKey) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required for recording payments");
        }

        String operation = OP_PREFIX + tenantId;
        String cleanRef = trimToNull(request.getExternalTransactionRef());
        String cleanNotes = trimToNull(request.getNotes());
        String currency = request.getCurrency() != null ? request.getCurrency().trim().toUpperCase() : "INR";
        int amountPaise = request.getAmountPaise();

        String rawFingerprint = tenantId + "|" + bookingId + "|" + request.getMethod() + "|"
                + amountPaise + "|" + currency + "|" + (cleanRef != null ? cleanRef : "") + "|"
                + (cleanNotes != null ? cleanNotes : "");
        String fingerprint = idempotencyService.fingerprint(rawFingerprint);

        Optional<IdempotencyRecord> existing = idempotencyService.findExisting(actorUserId, operation, idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecord rec = existing.get();
            idempotencyService.validateFingerprint(rec, fingerprint);
            return bookingId;
        }

        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        tenantAccessService.requireOfflinePaymentPermission(ctx);

        BookingDetails lookupBooking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (!lookupBooking.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Booking does not belong to this tenant.");
        }
        tenantAccessService.requireGroundScope(ctx, lookupBooking.getReservation().getGround(), tenantId);

        // Strict lock order matching cancellation/confirmation: inventory_reservations -> booking_details
        InventoryReservation lockedReservation = reservationRepository
                .findByIdForUpdate(lookupBooking.getReservation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

        BookingDetails lockedBooking = bookingDetailsRepository
                .findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (lockedReservation.getReservationStatus() != ReservationStatus.CONFIRMED) {
            throw new InvalidBookingStateException(
                    "Offline payments can only be recorded on CONFIRMED bookings (current status: "
                            + lockedReservation.getReservationStatus() + ")");
        }

        int alreadyCollected = paymentRecordRepository.sumRecordedAmountByBookingId(lockedBooking.getId());
        validateOfflineMethod(request.getMethod());
        validatePaymentInputs(lockedBooking, amountPaise, currency, alreadyCollected);

        PaymentRecord record = buildPaymentRecord(
                lockedBooking, ctx.user(), request.getMethod(), amountPaise, currency, cleanRef, cleanNotes, idempotencyKey
        );
        PaymentRecord saved = paymentRecordRepository.save(record);

        recordPaymentAudit(lockedReservation, ctx.user(), request.getMethod(), amountPaise, saved.getId(), idempotencyKey);
        financialPostingService.enqueueForCapturedPayment(saved, false);

        IdempotencyRecord idem = new IdempotencyRecord();
        idem.setUser(ctx.user());
        idem.setOperation(operation);
        idem.setIdempotencyKey(idempotencyKey);
        idem.setRequestFingerprint(fingerprint);
        idem.setResultResourceId(saved.getId());
        idem.setResponseStatusCode(201);
        idem.setExpiresAt(Instant.now().plusSeconds(24 * 3600L));
        idempotencyRecordRepository.save(idem);

        // Minimal AFTER_COMMIT invalidation (contains zero PII / financial figures)
        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.PAYMENT_RECORDED,
                tenantId,
                lookupBooking.getReservation().getGround().getVenue().getId(),
                lookupBooking.getReservation().getGround().getId(),
                lockedReservation.getId(),
                lockedReservation.getStartTime(),
                lockedReservation.getEndTime()
        ));

        return lockedBooking.getId();
    }

    @Transactional(readOnly = true)
    public List<PaymentRecordResponse> listPaymentsForBooking(UUID tenantId, UUID bookingId, UUID actorUserId) {
        TenantAccessService.PosAccessContext ctx = tenantAccessService.requirePosAccess(actorUserId, tenantId);
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Booking does not belong to this tenant.");
        }
        tenantAccessService.requireGroundScope(ctx, booking.getReservation().getGround(), tenantId);

        return paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(bookingId)
                .stream()
                .map(OfflinePaymentService::toResponse)
                .toList();
    }

    public static PaymentRecordResponse toResponse(PaymentRecord p) {
        PaymentRecordResponse dto = new PaymentRecordResponse();
        dto.setPaymentId(p.getId());
        dto.setBookingId(p.getBooking().getId());
        dto.setAmountPaise(p.getAmountPaise());
        dto.setCurrency(p.getCurrency());
        dto.setPaymentMethod(p.getPaymentMethod().name());
        dto.setVerificationType(p.getVerificationType().name());
        dto.setStatus(p.getPaymentRecordStatus().name());
        dto.setExternalTransactionRef(p.getExternalTransactionRef());
        dto.setNotes(p.getNotes());
        dto.setRecordedByUserId(p.getRecordedByUser() != null ? p.getRecordedByUser().getId() : null);
        dto.setRecordedByName(p.getRecordedByUser() != null ? p.getRecordedByUser().getFullName() : null);
        dto.setReceivedAt(p.getReceivedAt());
        dto.setCreatedAt(p.getCreatedAt());
        return dto;
    }

    private void validateOfflineMethod(PaymentMethod method) {
        if (method != PaymentMethod.CASH && method != PaymentMethod.UPI_OFFLINE) {
            throw new IllegalArgumentException("Offline payment recording supports only CASH or UPI_OFFLINE");
        }
    }

    private void validatePaymentInputs(
            BookingDetails booking, int amountPaise, String currency, int alreadyCollectedPaise) {
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Payment amount must be strictly positive");
        }
        if (!booking.getCurrency().equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException(
                    "Payment currency (" + currency + ") must match booking currency (" + booking.getCurrency() + ")");
        }
        int remaining = booking.getPriceSnapshotPaise() - alreadyCollectedPaise;
        if (amountPaise > remaining) {
            throw new IllegalArgumentException(
                    "Payment amount (" + amountPaise + " paise) exceeds remaining outstanding balance (" + remaining + " paise)");
        }
    }

    private PaymentRecord buildPaymentRecord(
            BookingDetails booking,
            User actorUser,
            PaymentMethod method,
            int amountPaise,
            String currency,
            String externalTransactionRef,
            String notes,
            String idempotencyKey) {
        PaymentRecord record = new PaymentRecord();
        record.setBooking(booking);
        record.setTenant(booking.getTenant());
        record.setAmountPaise(amountPaise);
        record.setCurrency(currency);
        record.setPaymentMethod(method);
        record.setVerificationType(PaymentVerificationType.STAFF_RECORDED);
        record.setPaymentRecordStatus(PaymentRecordStatus.RECORDED);
        record.setExternalTransactionRef(trimToNull(externalTransactionRef));
        record.setNotes(trimToNull(notes));
        record.setRecordedByUser(actorUser);
        record.setReceivedAt(Instant.now());
        record.setIdempotencyKey(idempotencyKey);
        record.setCorrelationId(idempotencyKey);
        return record;
    }

    private void recordPaymentAudit(
            InventoryReservation reservation,
            User actorUser,
            PaymentMethod method,
            int amountPaise,
            UUID paymentId,
            String correlationId) {
        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(ReservationStatus.CONFIRMED.name());
        event.setNewStatus(ReservationStatus.CONFIRMED.name());
        event.setActorUser(actorUser);
        event.setActorType(ActorType.USER);
        event.setReason("Staff-recorded offline payment (" + method + ", " + amountPaise
                + " paise, paymentId=" + paymentId + ")");
        event.setCorrelationId(correlationId);
        auditRepository.save(event);
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }
}
