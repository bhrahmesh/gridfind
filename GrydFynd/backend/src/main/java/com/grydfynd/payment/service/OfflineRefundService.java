package com.grydfynd.payment.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundReason;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.RefundRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Records explicit staff/owner-verified offline disbursements (CASH, UPI_OFFLINE) as STAFF_RECORDED refunds.
 * GROUND_STAFF is strictly excluded via TenantAccessService.requireRefundExecutionAccess.
 */
@Service
public class OfflineRefundService {

    private final TenantAccessService tenantAccessService;
    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final RefundRepository refundRepository;
    private final RefundEligibilityService eligibilityService;
    private final RefundStateService refundStateService;

    public OfflineRefundService(
            TenantAccessService tenantAccessService,
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            PaymentRecordRepository paymentRecordRepository,
            RefundRepository refundRepository,
            RefundEligibilityService eligibilityService,
            RefundStateService refundStateService) {
        this.tenantAccessService = tenantAccessService;
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.refundRepository = refundRepository;
        this.eligibilityService = eligibilityService;
        this.refundStateService = refundStateService;
    }

    @Transactional
    public Refund recordNewOfflineRefund(
            UUID tenantId,
            UUID bookingId,
            UUID paymentRecordId,
            int amountPaise,
            PaymentMethod method,
            RefundReason reason,
            String externalTransactionRef,
            Instant paidAt,
            String notes,
            String idempotencyKey,
            UUID actorUserId) {

        TenantAccessService.AccessContext ctx = tenantAccessService.requireRefundExecutionAccess(actorUserId, tenantId);
        validateOfflineRefundMethod(method);
        String cleanRef = trimToNull(externalTransactionRef);
        if (method == PaymentMethod.UPI_OFFLINE && cleanRef == null) {
            throw new IllegalArgumentException("External UPI transaction reference is required for UPI_OFFLINE refunds.");
        }
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Offline refund amount must be positive.");
        }

        String cleanKey = trimToNull(idempotencyKey);
        if (cleanKey != null) {
            Optional<Refund> existing = refundRepository.findByPaymentRecordIdAndIdempotencyKey(paymentRecordId, cleanKey);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        BookingDetails lookup = bookingDetailsRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!lookup.getTenant().getId().equals(tenantId)) {
            throw new IllegalArgumentException("Booking does not belong to specified tenant.");
        }

        // Canonical lock order: inventory_reservations -> booking_details -> payment_records (id ASC)
        reservationRepository.findByIdForUpdate(lookup.getReservation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));
        BookingDetails lockedBooking = bookingDetailsRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        List<PaymentRecord> lockedRecords = paymentRecordRepository.findAllByBookingIdForUpdateOrderByIdAsc(bookingId);

        PaymentRecord pr = lockedRecords.stream()
                .filter(r -> r.getId().equals(paymentRecordId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found for booking: " + paymentRecordId));

        RefundEligibilityService.PaymentBalanceSummary bal = eligibilityService.computePaymentBalance(pr);
        if (amountPaise > bal.remainingRefundablePaise()) {
            throw new IllegalArgumentException("Offline refund amount (" + amountPaise
                    + " paise) exceeds remaining refundable amount (" + bal.remainingRefundablePaise() + " paise).");
        }

        Instant effectiveProcessedAt = paidAt != null ? paidAt : Instant.now();
        Refund refund = new Refund();
        refund.setRefundReference(generateRefundReference());
        refund.setTenant(lockedBooking.getTenant());
        refund.setBooking(lockedBooking);
        refund.setPaymentRecord(pr);
        refund.setAmountPaise(amountPaise);
        refund.setCurrency(pr.getCurrency());
        refund.setRefundMethod(method);
        refund.setVerificationType(PaymentVerificationType.STAFF_RECORDED);
        refund.setRefundStatus(RefundStatus.PROCESSED);
        refund.setRefundReason(reason != null ? reason : RefundReason.APPROVED_PARTIAL_REFUND);
        refund.setRefundNotes(trimToNull(notes));
        refund.setExternalTransactionRef(cleanRef);
        refund.setCorrelationReference("OFFLINE-" + lockedBooking.getBookingReference() + "-" + refund.getRefundReference());
        refund.setRequestedByUser(ctx.user());
        refund.setRequestedAt(effectiveProcessedAt);
        refund.setProcessedAt(effectiveProcessedAt);
        refund.setIdempotencyKey(cleanKey);
        refund.setUpdatedAt(Instant.now());

        Refund saved = refundRepository.save(refund);
        refundStateService.recordInitialState(
                saved,
                resolveActorType(ctx),
                ctx.user(),
                "Offline " + method.name() + " refund recorded as PROCESSED" + (cleanRef != null ? " (ref=" + cleanRef + ")" : ""),
                saved.getCorrelationReference()
        );
        return saved;
    }

    /**
     * Completes a previously REQUESTED STAFF_RECORDED refund (e.g., created when a cash/UPI_OFFLINE booking was cancelled)
     * once the owner/finance manager records explicit disbursement proof and timestamp.
     */
    @Transactional
    public Refund settlePendingOfflineRefund(
            UUID tenantId,
            UUID refundId,
            PaymentMethod method,
            String externalTransactionRef,
            Instant paidAt,
            String notes,
            UUID actorUserId) {

        TenantAccessService.AccessContext ctx = tenantAccessService.requireRefundExecutionAccess(actorUserId, tenantId);
        Refund lookup = refundRepository.findById(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (!lookup.getTenant().getId().equals(tenantId)) {
            throw new IllegalArgumentException("Refund does not belong to specified tenant.");
        }

        reservationRepository.findByIdForUpdate(lookup.getBooking().getReservation().getId());
        bookingDetailsRepository.findByIdForUpdate(lookup.getBooking().getId());
        paymentRecordRepository.findAllByBookingIdForUpdateOrderByIdAsc(lookup.getBooking().getId());
        Refund locked = refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found"));

        if (locked.getVerificationType() != PaymentVerificationType.STAFF_RECORDED) {
            throw new IllegalArgumentException("Only STAFF_RECORDED refunds can be settled as offline disbursements.");
        }
        if (locked.getRefundStatus() == RefundStatus.PROCESSED) {
            return locked;
        }
        if (locked.getRefundStatus() != RefundStatus.REQUESTED) {
            throw new IllegalStateException("Cannot settle offline refund in status: " + locked.getRefundStatus());
        }

        PaymentMethod chosenMethod = method != null ? method : locked.getRefundMethod();
        validateOfflineRefundMethod(chosenMethod);
        String cleanRef = trimToNull(externalTransactionRef);
        if (chosenMethod == PaymentMethod.UPI_OFFLINE && cleanRef == null) {
            throw new IllegalArgumentException("External UPI transaction reference is required for UPI_OFFLINE refunds.");
        }

        locked.setRefundMethod(chosenMethod);
        if (cleanRef != null) {
            locked.setExternalTransactionRef(cleanRef);
        }
        if (notes != null && !notes.isBlank()) {
            locked.setRefundNotes(notes.trim());
        }

        return refundStateService.transition(
                locked,
                RefundStatus.PROCESSED,
                resolveActorType(ctx),
                ctx.user(),
                "Offline disbursement recorded (" + chosenMethod.name() + ")" + (cleanRef != null ? ", ref=" + cleanRef : ""),
                null,
                null,
                null,
                paidAt != null ? paidAt : Instant.now()
        );
    }

    private void validateOfflineRefundMethod(PaymentMethod method) {
        if (method != PaymentMethod.CASH && method != PaymentMethod.UPI_OFFLINE) {
            throw new IllegalArgumentException("Offline refund method must be CASH or UPI_OFFLINE.");
        }
    }

    private ActorType resolveActorType(TenantAccessService.AccessContext ctx) {
        return ActorType.USER;
    }

    private static String generateRefundReference() {
        long rnd = ThreadLocalRandom.current().nextLong(100000L, 999999L);
        long ts = Instant.now().getEpochSecond() % 100000L;
        return "RFND-" + ts + "-" + rnd;
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
