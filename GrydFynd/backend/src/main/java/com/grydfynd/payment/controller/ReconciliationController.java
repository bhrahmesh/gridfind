package com.grydfynd.payment.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.dto.ReconciliationCaseResponse;
import com.grydfynd.payment.dto.RefundResponse;
import com.grydfynd.payment.dto.ResolveReconciliationCaseRequest;
import com.grydfynd.payment.entity.PaymentCompensation;
import com.grydfynd.payment.entity.ReconciliationCase;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.CompensationStatus;
import com.grydfynd.payment.enums.ReconciliationCaseStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import com.grydfynd.payment.repository.ReconciliationCaseRepository;
import com.grydfynd.payment.service.*;
import com.grydfynd.tenant.service.TenantAccessService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Operational finance & reconciliation administration console endpoints
 * (strictly restricted to FINANCE_MANAGER, VENUE_OWNER on own tenant, and PLATFORM_ADMIN).
 */
@RestController
@RequestMapping("/api/v1/admin/finance/reconciliation")
public class ReconciliationController {

    private final TenantAccessService tenantAccessService;
    private final ReconciliationCaseRepository caseRepository;
    private final ReconciliationClaimService claimService;
    private final ReconciliationWorker reconciliationWorker;
    private final ReconciliationMetricsService metricsService;
    private final PaymentCompensationRepository compensationRepository;
    private final PaymentCompensationService compensationService;

    public ReconciliationController(
            TenantAccessService tenantAccessService,
            ReconciliationCaseRepository caseRepository,
            ReconciliationClaimService claimService,
            ReconciliationWorker reconciliationWorker,
            ReconciliationMetricsService metricsService,
            PaymentCompensationRepository compensationRepository,
            PaymentCompensationService compensationService) {
        this.tenantAccessService = tenantAccessService;
        this.caseRepository = caseRepository;
        this.claimService = claimService;
        this.reconciliationWorker = reconciliationWorker;
        this.metricsService = metricsService;
        this.compensationRepository = compensationRepository;
        this.compensationService = compensationService;
    }

    @GetMapping("/metrics")
    public ResponseEntity<ReconciliationMetricsService.ReconciliationMetricsDto> getMetrics(
            @RequestParam(required = false) UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), tenantId);
        return ResponseEntity.ok(metricsService.getMetrics());
    }

    @GetMapping("/cases")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<ReconciliationCaseResponse>> listCases(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) ReconciliationCaseStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        TenantAccessService.ReconciliationAccessScope scope =
                tenantAccessService.resolveReconciliationScope(principal.getId(), tenantId);

        UUID effectiveTenantFilter = tenantId;
        if (effectiveTenantFilter == null && !scope.unrestrictedGlobal()) {
            effectiveTenantFilter = scope.allowedTenantIds().iterator().next();
        }

        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<ReconciliationCaseResponse> result = caseRepository.findCases(effectiveTenantFilter, status, pageable)
                .map(ReconciliationController::toCaseDto);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/cases/{caseId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ReconciliationCaseResponse> getCaseDetail(
            @PathVariable UUID caseId,
            @AuthenticationPrincipal UserPrincipal principal) {
        ReconciliationCase rc = caseRepository.findByIdWithDetails(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation case not found: " + caseId));
        authorizeTenantScope(principal.getId(), rc.getTenant().getId());
        return ResponseEntity.ok(toCaseDto(rc));
    }

    @PostMapping("/cases/{caseId}/acknowledge")
    @Transactional
    public ResponseEntity<ReconciliationCaseResponse> acknowledgeCase(
            @PathVariable UUID caseId,
            @AuthenticationPrincipal UserPrincipal principal) {

        ReconciliationCase rc = caseRepository.findByIdForUpdate(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation case not found: " + caseId));
        TenantAccessService.ReconciliationAccessScope scope = authorizeTenantScope(principal.getId(), rc.getTenant().getId());

        if (rc.getStatus() == ReconciliationCaseStatus.OPEN) {
            rc.setStatus(ReconciliationCaseStatus.IN_REVIEW);
            rc.setAssignedReviewer(scope.user());
            rc.setUpdatedAt(Instant.now());
            caseRepository.save(rc);
        }
        return ResponseEntity.ok(toCaseDto(caseRepository.findByIdWithDetails(caseId).orElseThrow()));
    }

    @PostMapping("/cases/{caseId}/retry-work")
    @Transactional
    public ResponseEntity<ReconciliationCaseResponse> retryCaseWork(
            @PathVariable UUID caseId,
            @AuthenticationPrincipal UserPrincipal principal) {

        ReconciliationCase rc = caseRepository.findByIdWithDetails(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation case not found: " + caseId));
        authorizeTenantScope(principal.getId(), rc.getTenant().getId());

        if (rc.getReconciliationWork() != null) {
            claimService.reopenForRetry(
                    rc.getReconciliationWork().getId(),
                    principal.getId(),
                    "Manual retry reopened via finance console"
            );
        }
        rc.setStatus(ReconciliationCaseStatus.RECONCILIATION_REQUESTED);
        rc.setUpdatedAt(Instant.now());
        caseRepository.save(rc);
        return ResponseEntity.ok(toCaseDto(caseRepository.findByIdWithDetails(caseId).orElseThrow()));
    }

    @PostMapping("/cases/{caseId}/resolve")
    @Transactional
    public ResponseEntity<ReconciliationCaseResponse> resolveCase(
            @PathVariable UUID caseId,
            @Valid @RequestBody ResolveReconciliationCaseRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        ReconciliationCase rc = caseRepository.findByIdForUpdate(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Reconciliation case not found: " + caseId));
        TenantAccessService.ReconciliationAccessScope scope = authorizeTenantScope(principal.getId(), rc.getTenant().getId());

        if (rc.getStatus() == ReconciliationCaseStatus.RESOLVED) {
            return ResponseEntity.ok(toCaseDto(caseRepository.findByIdWithDetails(caseId).orElseThrow()));
        }

        boolean override = Boolean.TRUE.equals(request.adminOverride());
        if (override && !scope.platformAdmin()) {
            throw new AccessDeniedException("Only PLATFORM_ADMIN can force override close unresolved reconciliation cases.");
        }

        // Prevent arbitrary closing without verifying underlying unresolved state
        if (!override && rc.getRefund() != null
                && rc.getRefund().getRefundStatus() != RefundStatus.PROCESSED
                && rc.getRefund().getRefundStatus() != RefundStatus.FAILED) {
            throw new IllegalStateException(
                    "Cannot resolve case while linked refund is still " + rc.getRefund().getRefundStatus()
                            + ". Reconcile or settle the refund first.");
        }

        Instant now = Instant.now();
        rc.setStatus(override ? ReconciliationCaseStatus.DISMISSED : ReconciliationCaseStatus.RESOLVED);
        rc.setResolutionNotes(request.resolutionNotes().trim());
        rc.setResolvedByUser(scope.user());
        rc.setResolvedAt(now);
        rc.setUpdatedAt(now);
        caseRepository.save(rc);

        return ResponseEntity.ok(toCaseDto(caseRepository.findByIdWithDetails(caseId).orElseThrow()));
    }

    @PostMapping("/run")
    public ResponseEntity<Map<String, Object>> runReconciliationBatch(
            @RequestParam(required = false) UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), tenantId);
        int processed = reconciliationWorker.processBatch();
        return ResponseEntity.ok(Map.of(
                "processedWorkCount", processed,
                "executedAt", Instant.now()
        ));
    }

    @PostMapping("/compensations/{compensationId}/execute")
    public ResponseEntity<RefundResponse> executeCompensation(
            @PathVariable UUID compensationId,
            @AuthenticationPrincipal UserPrincipal principal) {
        PaymentCompensation comp = compensationRepository.findById(compensationId)
                .orElseThrow(() -> new ResourceNotFoundException("Compensation not found: " + compensationId));
        authorizeTenantScope(principal.getId(), comp.getTenant().getId());

        Refund refund = compensationService.executeCompensation(compensationId, principal.getId(), false);
        return ResponseEntity.ok(RefundQueryService.toRefundDto(refund));
    }

    private TenantAccessService.ReconciliationAccessScope authorizeTenantScope(UUID userId, UUID tenantId) {
        return tenantAccessService.resolveReconciliationScope(userId, tenantId);
    }

    private static ReconciliationCaseResponse toCaseDto(ReconciliationCase rc) {
        return new ReconciliationCaseResponse(
                rc.getId(),
                rc.getCaseNumber(),
                rc.getTenant().getId(),
                rc.getTenant().getBusinessName(),
                rc.getBooking() != null ? rc.getBooking().getId() : null,
                rc.getBooking() != null ? rc.getBooking().getBookingReference() : null,
                rc.getPaymentAttempt() != null ? rc.getPaymentAttempt().getId() : null,
                rc.getPaymentRecord() != null ? rc.getPaymentRecord().getId() : null,
                rc.getRefund() != null ? rc.getRefund().getId() : null,
                rc.getRefund() != null ? rc.getRefund().getRefundReference() : null,
                rc.getWebhookEvent() != null ? rc.getWebhookEvent().getId() : null,
                rc.getReconciliationWork() != null ? rc.getReconciliationWork().getId() : null,
                rc.getReconciliationWork() != null ? rc.getReconciliationWork().getStatus().name() : null,
                rc.getCaseType().name(),
                rc.getStatus().name(),
                rc.getAttemptCount(),
                rc.getLastAttemptedAt(),
                rc.getSanitizedFailureReason(),
                rc.getResolutionNotes(),
                rc.getResolvedByUser() != null ? rc.getResolvedByUser().getId() : null,
                rc.getResolvedByUser() != null ? rc.getResolvedByUser().getFullName() : null,
                rc.getResolvedAt(),
                rc.getCreatedAt(),
                rc.getUpdatedAt()
        );
    }
}
