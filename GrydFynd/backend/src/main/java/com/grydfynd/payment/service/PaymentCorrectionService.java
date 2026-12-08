package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.posting.FinancialPostingService;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.PaymentCorrectionType;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.repository.PaymentCorrectionRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable accounting correction workflow for erroneous STAFF_RECORDED offline payments.
 * Gateway-verified/simulated captures cannot be voided here; they must use gateway refund workflows.
 */
@Service
public class PaymentCorrectionService {

    private final TenantAccessService tenantAccessService;
    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final RefundEligibilityService eligibilityService;
    private final FinancialPostingService financialPostingService;

    public PaymentCorrectionService(
            TenantAccessService tenantAccessService,
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            PaymentRecordRepository paymentRecordRepository,
            PaymentCorrectionRepository correctionRepository,
            RefundEligibilityService eligibilityService,
            FinancialPostingService financialPostingService) {
        this.tenantAccessService = tenantAccessService;
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.correctionRepository = correctionRepository;
        this.eligibilityService = eligibilityService;
        this.financialPostingService = financialPostingService;
    }

    @Transactional
    public PaymentCorrection createCorrection(
            UUID tenantId,
            UUID paymentRecordId,
            PaymentCorrectionType correctionType,
            int correctionDeltaPaise,
            String reason,
            String idempotencyKey,
            UUID actorUserId) {

        TenantAccessService.AccessContext ctx =
                tenantAccessService.requireDiscretionaryOrCorrectionAccess(actorUserId, tenantId);

        if (correctionDeltaPaise <= 0) {
            throw new IllegalArgumentException("Correction delta paise must be strictly positive.");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Correction reason is mandatory for audit integrity.");
        }

        String cleanKey = (idempotencyKey != null && !idempotencyKey.isBlank()) ? idempotencyKey.trim() : null;
        if (cleanKey != null) {
            Optional<PaymentCorrection> existing =
                    correctionRepository.findByPaymentRecordIdAndIdempotencyKey(paymentRecordId, cleanKey);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        PaymentRecord lookup = paymentRecordRepository.findById(paymentRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found: " + paymentRecordId));
        if (!lookup.getTenant().getId().equals(tenantId)) {
            throw new IllegalArgumentException("PaymentRecord does not belong to specified tenant.");
        }

        BookingDetails booking = lookup.getBooking();
        reservationRepository.findByIdForUpdate(booking.getReservation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));
        BookingDetails lockedBooking = bookingDetailsRepository.findByIdForUpdate(booking.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        List<PaymentRecord> lockedRecords = paymentRecordRepository.findAllByBookingIdForUpdateOrderByIdAsc(lockedBooking.getId());

        PaymentRecord lockedPr = lockedRecords.stream()
                .filter(r -> r.getId().equals(paymentRecordId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found"));

        if (lockedPr.getVerificationType() != PaymentVerificationType.STAFF_RECORDED) {
            throw new IllegalArgumentException(
                    "Cannot apply offline payment correction to " + lockedPr.getVerificationType()
                            + " payment. Use gateway refund workflow instead.");
        }

        RefundEligibilityService.PaymentBalanceSummary bal = eligibilityService.computePaymentBalance(lockedPr);
        if (correctionDeltaPaise > bal.remainingRefundablePaise()) {
            throw new IllegalArgumentException("Correction amount (" + correctionDeltaPaise
                    + " paise) exceeds remaining unrefunded payment balance (" + bal.remainingRefundablePaise() + " paise).");
        }

        PaymentCorrection correction = new PaymentCorrection();
        correction.setTenant(lockedBooking.getTenant());
        correction.setBooking(lockedBooking);
        correction.setPaymentRecord(lockedPr);
        correction.setCorrectionType(correctionType != null ? correctionType : PaymentCorrectionType.AMOUNT_ADJUSTMENT_DOWN);
        correction.setOriginalRecordedPaise(lockedPr.getAmountPaise());
        correction.setCorrectionDeltaPaise(correctionDeltaPaise);
        correction.setCurrency(lockedPr.getCurrency());
        correction.setReason(reason.trim());
        correction.setCorrectedByUser(ctx.user());
        correction.setIdempotencyKey(cleanKey);

        PaymentCorrection saved = correctionRepository.save(correction);
        financialPostingService.enqueueForPaymentCorrection(saved);
        return saved;
    }
}
