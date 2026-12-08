package com.grydfynd.payment.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.dto.*;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.RefundReason;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.RefundRepository;
import com.grydfynd.payment.service.*;
import com.grydfynd.tenant.service.TenantAccessService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for refunds (gateway & offline), payment corrections,
 * refund retry/reconciliation triggers, and booking/tenant refund visibility.
 */
@RestController
@RequestMapping("/api/v1")
public class RefundController {

    private final RefundOrchestrationService refundOrchestrationService;
    private final OfflineRefundService offlineRefundService;
    private final PaymentCorrectionService correctionService;
    private final RefundQueryService refundQueryService;
    private final RefundRepository refundRepository;
    private final TenantAccessService tenantAccessService;

    public RefundController(
            RefundOrchestrationService refundOrchestrationService,
            OfflineRefundService offlineRefundService,
            PaymentCorrectionService correctionService,
            RefundQueryService refundQueryService,
            RefundRepository refundRepository,
            TenantAccessService tenantAccessService) {
        this.refundOrchestrationService = refundOrchestrationService;
        this.offlineRefundService = offlineRefundService;
        this.correctionService = correctionService;
        this.refundQueryService = refundQueryService;
        this.refundRepository = refundRepository;
        this.tenantAccessService = tenantAccessService;
    }

    @GetMapping("/bookings/{bookingId}/refunds")
    public ResponseEntity<List<RefundResponse>> getBookingRefunds(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(refundQueryService.listRefundsForBooking(bookingId, principal.getId()));
    }

    @GetMapping("/tenants/{tenantId}/refunds")
    public ResponseEntity<Page<RefundResponse>> getTenantRefunds(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) UUID groundId,
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(required = false) RefundReason reason,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        Instant fromTs = parseOptionalTimestamp(from, "from");
        Instant toTs = parseOptionalTimestamp(to, "to");
        return ResponseEntity.ok(refundQueryService.listTenantRefunds(
                tenantId, principal.getId(), venueId, groundId, status, reason, method, fromTs, toTs, page, size
        ));
    }

    @GetMapping("/tenants/{tenantId}/refunds/{refundId}")
    public ResponseEntity<RefundDetailResponse> getTenantRefundDetail(
            @PathVariable UUID tenantId,
            @PathVariable UUID refundId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(refundQueryService.getTenantRefundDetail(tenantId, refundId, principal.getId()));
    }

    @PostMapping("/tenants/{tenantId}/refunds/gateway")
    public ResponseEntity<RefundResponse> createGatewayRefund(
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateGatewayRefundRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {

        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        boolean dispatch = request.dispatchImmediately() == null || request.dispatchImmediately();
        Refund created = refundOrchestrationService.createAndDispatchGatewayRefund(
                tenantId,
                request.bookingId(),
                request.paymentRecordId(),
                request.amountPaise(),
                request.reason(),
                request.notes(),
                idempotencyKey,
                principal.getId(),
                dispatch
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(RefundQueryService.toRefundDto(created));
    }

    @PostMapping("/tenants/{tenantId}/refunds/offline")
    public ResponseEntity<RefundResponse> recordOfflineRefund(
            @PathVariable UUID tenantId,
            @Valid @RequestBody RecordOfflineRefundRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {

        Refund created = offlineRefundService.recordNewOfflineRefund(
                tenantId,
                request.bookingId(),
                request.paymentRecordId(),
                request.amountPaise(),
                request.method(),
                request.reason(),
                request.externalTransactionRef(),
                request.paidAt(),
                request.notes(),
                idempotencyKey,
                principal.getId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(RefundQueryService.toRefundDto(created));
    }

    @PostMapping("/tenants/{tenantId}/refunds/{refundId}/settle-offline")
    public ResponseEntity<RefundResponse> settleOfflineRefund(
            @PathVariable UUID tenantId,
            @PathVariable UUID refundId,
            @Valid @RequestBody(required = false) SettleOfflineRefundRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        Refund settled = offlineRefundService.settlePendingOfflineRefund(
                tenantId,
                refundId,
                request != null ? request.method() : null,
                request != null ? request.externalTransactionRef() : null,
                request != null ? request.paidAt() : null,
                request != null ? request.notes() : null,
                principal.getId()
        );
        return ResponseEntity.ok(RefundQueryService.toRefundDto(settled));
    }

    @PostMapping("/tenants/{tenantId}/refunds/{refundId}/retry")
    public ResponseEntity<RefundResponse> retryFailedRefund(
            @PathVariable UUID tenantId,
            @PathVariable UUID refundId,
            @Valid @RequestBody(required = false) RetryRefundRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        tenantAccessService.requireRefundExecutionAccess(principal.getId(), tenantId);
        Refund existing = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (!existing.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Refund does not belong to this tenant.");
        }

        boolean dispatch = request == null || request.dispatchImmediately() == null || request.dispatchImmediately();
        Refund retried = refundOrchestrationService.retryFailedRefund(
                refundId,
                principal.getId(),
                request != null ? request.notes() : null,
                dispatch
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(RefundQueryService.toRefundDto(retried));
    }

    @PostMapping("/tenants/{tenantId}/refunds/{refundId}/reconcile")
    public ResponseEntity<RefundResponse> reconcileRefund(
            @PathVariable UUID tenantId,
            @PathVariable UUID refundId,
            @AuthenticationPrincipal UserPrincipal principal) {

        tenantAccessService.requireRefundExecutionAccess(principal.getId(), tenantId);
        Refund existing = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (!existing.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Refund does not belong to this tenant.");
        }

        Refund reconciled = refundOrchestrationService.dispatchRefund(
                refundId,
                principal.getId(),
                ActorType.USER,
                false
        );
        return ResponseEntity.ok(RefundQueryService.toRefundDto(reconciled));
    }

    @PostMapping("/tenants/{tenantId}/payments/{paymentRecordId}/corrections")
    public ResponseEntity<PaymentCorrectionResponse> recordPaymentCorrection(
            @PathVariable UUID tenantId,
            @PathVariable UUID paymentRecordId,
            @Valid @RequestBody RecordPaymentCorrectionRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {

        PaymentCorrection saved = correctionService.createCorrection(
                tenantId,
                paymentRecordId,
                request.correctionType(),
                request.correctionDeltaPaise(),
                request.reason(),
                idempotencyKey,
                principal.getId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(RefundQueryService.toCorrectionDto(saved));
    }

    @GetMapping("/tenants/{tenantId}/bookings/{bookingId}/corrections")
    public ResponseEntity<List<PaymentCorrectionResponse>> listBookingCorrections(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(refundQueryService.listCorrectionsForBooking(tenantId, bookingId, principal.getId()));
    }

    private Instant parseOptionalTimestamp(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid ISO-8601 timestamp for '" + field + "': " + raw);
        }
    }
}
