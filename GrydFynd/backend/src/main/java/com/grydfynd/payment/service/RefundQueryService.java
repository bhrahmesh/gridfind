package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.dto.*;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.RefundReason;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentCorrectionRepository;
import com.grydfynd.payment.repository.RefundAuditEventRepository;
import com.grydfynd.payment.repository.RefundRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read-only query and DTO mapping service for Refunds, Audit Timelines,
 * Cancellation Previews, and Payment Corrections.
 */
@Service
public class RefundQueryService {

    private final RefundRepository refundRepository;
    private final RefundAuditEventRepository auditEventRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final RefundEligibilityService eligibilityService;
    private final TenantAccessService tenantAccessService;

    public RefundQueryService(
            RefundRepository refundRepository,
            RefundAuditEventRepository auditEventRepository,
            PaymentCorrectionRepository correctionRepository,
            BookingDetailsRepository bookingDetailsRepository,
            RefundEligibilityService eligibilityService,
            TenantAccessService tenantAccessService) {
        this.refundRepository = refundRepository;
        this.auditEventRepository = auditEventRepository;
        this.correctionRepository = correctionRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.eligibilityService = eligibilityService;
        this.tenantAccessService = tenantAccessService;
    }

    public static CancellationPreviewResponse toPreviewDto(RefundEligibilityService.RefundCalculationResult calc) {
        List<CancellationPreviewResponse.AllocationLineDto> allocs = calc.allocations().stream()
                .map(a -> new CancellationPreviewResponse.AllocationLineDto(
                        a.paymentRecordId(),
                        a.paymentMethod().name(),
                        a.verificationType().name(),
                        a.grossAmountPaise(),
                        a.validCollectedPaise(),
                        a.alreadyReservedPaise(),
                        a.remainingRefundablePaise(),
                        a.allocatedRefundPaise(),
                        a.gatewayName()
                ))
                .toList();

        return new CancellationPreviewResponse(
                calc.bookingId(),
                calc.bookingReference(),
                calc.allowed(),
                calc.disallowReason(),
                calc.customerInitiated(),
                calc.reasonCode().name(),
                calc.policy().policyName(),
                calc.policy().policyVersion(),
                calc.policy().calculationBasis().name(),
                calc.policy().allocationStrategy().name(),
                calc.policy().legacyFallback(),
                calc.secondsBeforeStart(),
                calc.matchedRefundBps(),
                calc.matchedTierLabel(),
                calc.bookingValuePaise(),
                calc.grossCollectedPaise(),
                calc.correctionDeltaPaise(),
                calc.validCollectedPaise(),
                calc.alreadyRefundedOrReservedPaise(),
                calc.maxAdditionalRefundPaise(),
                calc.calculatedRefundPaise(),
                calc.cancellationChargePaise(),
                Instant.now(),
                allocs
        );
    }

    public static RefundResponse toRefundDto(Refund r) {
        BookingDetails b = r.getBooking();
        String groundName = null;
        String venueName = null;
        if (b != null && b.getReservation() != null && b.getReservation().getGround() != null) {
            groundName = b.getReservation().getGround().getName();
            if (b.getReservation().getGround().getVenue() != null) {
                venueName = b.getReservation().getGround().getVenue().getName();
            }
        }
        return new RefundResponse(
                r.getId(),
                r.getRefundReference(),
                r.getTenant().getId(),
                b != null ? b.getId() : null,
                b != null ? b.getBookingReference() : null,
                r.getPaymentRecord() != null ? r.getPaymentRecord().getId() : null,
                r.getCompensation() != null ? r.getCompensation().getId() : null,
                r.getAmountPaise(),
                r.getCurrency(),
                r.getRefundMethod().name(),
                r.getVerificationType().name(),
                r.getRefundStatus().name(),
                r.getRefundReason().name(),
                r.getRefundNotes(),
                r.getGatewayProvider(),
                r.getGatewayRefundId(),
                r.getExternalTransactionRef(),
                r.getCorrelationReference(),
                r.getFailureCode(),
                r.getFailureReason(),
                r.getRequestedByUser() != null ? r.getRequestedByUser().getId() : null,
                r.getRequestedByUser() != null ? r.getRequestedByUser().getFullName() : null,
                r.getRequestedAt(),
                r.getProcessedAt(),
                r.getCreatedAt(),
                r.getUpdatedAt(),
                groundName,
                venueName
        );
    }

    public static PaymentCorrectionResponse toCorrectionDto(PaymentCorrection c) {
        return new PaymentCorrectionResponse(
                c.getId(),
                c.getTenant().getId(),
                c.getBooking().getId(),
                c.getPaymentRecord().getId(),
                c.getCorrectionType().name(),
                c.getCorrectionDeltaPaise(),
                c.getReason(),
                c.getCorrectedByUser() != null ? c.getCorrectedByUser().getId() : null,
                c.getCorrectedByUser() != null ? c.getCorrectedByUser().getFullName() : null,
                c.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<RefundResponse> listRefundsForBooking(UUID bookingId, UUID actorUserId) {
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        boolean isCustomerOwner = booking.getCustomer() != null && booking.getCustomer().getId().equals(actorUserId);
        if (!isCustomerOwner) {
            tenantAccessService.requireRefundReadAccess(actorUserId, booking.getTenant().getId());
        }

        return refundRepository.findAllByBookingIdWithDetailsOrderByCreatedAtAsc(bookingId)
                .stream()
                .map(RefundQueryService::toRefundDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<RefundResponse> listTenantRefunds(
            UUID tenantId,
            UUID actorUserId,
            UUID venueId,
            UUID groundId,
            RefundStatus status,
            RefundReason reason,
            PaymentMethod method,
            Instant fromTs,
            Instant toTs,
            int page,
            int size) {

        tenantAccessService.requireRefundReadAccess(actorUserId, tenantId);
        int boundedSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), boundedSize);

        return refundRepository.findTenantRefunds(tenantId, venueId, groundId, status, reason, method, fromTs, toTs, pageable)
                .map(RefundQueryService::toRefundDto);
    }

    @Transactional(readOnly = true)
    public RefundDetailResponse getTenantRefundDetail(UUID tenantId, UUID refundId, UUID actorUserId) {
        tenantAccessService.requireRefundReadAccess(actorUserId, tenantId);
        Refund r = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (!r.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Refund does not belong to this tenant.");
        }

        BookingDetails b = r.getBooking();
        PaymentRecord pr = r.getPaymentRecord();
        RefundEligibilityService.PaymentBalanceSummary bal = eligibilityService.computePaymentBalance(pr);

        List<RefundDetailResponse.AuditEventDto> audits = auditEventRepository.findAllByRefundIdOrderByCreatedAtAsc(refundId)
                .stream()
                .map(a -> new RefundDetailResponse.AuditEventDto(
                        a.getId(),
                        a.getPreviousStatus(),
                        a.getNewStatus(),
                        a.getActorType().name(),
                        a.getActorUser() != null ? a.getActorUser().getFullName() : a.getActorType().name(),
                        a.getAmountPaise(),
                        a.getReason(),
                        a.getCorrelationId(),
                        a.getCreatedAt()
                ))
                .toList();

        List<PaymentCorrectionResponse> corrections = correctionRepository.findAllByPaymentRecordIdOrderByCreatedAtAsc(pr.getId())
                .stream()
                .map(RefundQueryService::toCorrectionDto)
                .toList();

        return new RefundDetailResponse(
                toRefundDto(r),
                b.getReservation().getReservationStatus().name(),
                b.getReservation().getStartTime(),
                b.getReservation().getEndTime(),
                b.getCustomerName() != null ? b.getCustomerName() : (b.getCustomer() != null ? b.getCustomer().getFullName() : "Guest"),
                bal.grossRecordedPaise(),
                bal.validCollectedPaise(),
                bal.remainingRefundablePaise(),
                pr.getGatewayPaymentId(),
                audits,
                corrections
        );
    }

    @Transactional(readOnly = true)
    public List<PaymentCorrectionResponse> listCorrectionsForBooking(UUID tenantId, UUID bookingId, UUID actorUserId) {
        tenantAccessService.requireRefundReadAccess(actorUserId, tenantId);
        BookingDetails booking = bookingDetailsRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        if (!booking.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Booking does not belong to this tenant.");
        }
        return correctionRepository.findAllByBookingIdOrderByCreatedAtAsc(bookingId)
                .stream()
                .map(RefundQueryService::toCorrectionDto)
                .toList();
    }
}
