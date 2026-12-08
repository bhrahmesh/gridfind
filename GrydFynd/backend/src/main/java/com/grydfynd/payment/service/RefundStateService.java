package com.grydfynd.payment.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.posting.FinancialPostingService;
import com.grydfynd.payment.entity.PaymentCompensation;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.entity.RefundAuditEvent;
import com.grydfynd.payment.enums.CompensationStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import com.grydfynd.payment.repository.RefundAuditEventRepository;
import com.grydfynd.payment.repository.RefundRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Enforces legal Refund state machine transitions, writes immutable audit trail entries,
 * and marks any linked PaymentCompensation RESOLVED once its gateway refund completes.
 */
@Service
public class RefundStateService {

    private static final Map<RefundStatus, Set<RefundStatus>> ALLOWED_TRANSITIONS = new EnumMap<>(RefundStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(RefundStatus.REQUESTED, EnumSet.of(
                RefundStatus.PROCESSING,
                RefundStatus.PROCESSED,
                RefundStatus.FAILED,
                RefundStatus.RECONCILIATION_REQUIRED
        ));
        ALLOWED_TRANSITIONS.put(RefundStatus.PROCESSING, EnumSet.of(
                RefundStatus.PROCESSED,
                RefundStatus.FAILED,
                RefundStatus.RECONCILIATION_REQUIRED
        ));
        ALLOWED_TRANSITIONS.put(RefundStatus.RECONCILIATION_REQUIRED, EnumSet.of(
                RefundStatus.PROCESSED,
                RefundStatus.FAILED
        ));
        ALLOWED_TRANSITIONS.put(RefundStatus.PROCESSED, EnumSet.noneOf(RefundStatus.class));
        ALLOWED_TRANSITIONS.put(RefundStatus.FAILED, EnumSet.noneOf(RefundStatus.class));
    }

    private final RefundRepository refundRepository;
    private final RefundAuditEventRepository auditEventRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final FinancialPostingService financialPostingService;

    public RefundStateService(
            RefundRepository refundRepository,
            RefundAuditEventRepository auditEventRepository,
            PaymentCompensationRepository compensationRepository,
            FinancialPostingService financialPostingService) {
        this.refundRepository = refundRepository;
        this.auditEventRepository = auditEventRepository;
        this.compensationRepository = compensationRepository;
        this.financialPostingService = financialPostingService;
    }

    public boolean canTransition(RefundStatus from, RefundStatus to) {
        if (from == to) {
            return true;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    @Transactional
    public Refund recordInitialState(
            Refund savedRefund,
            ActorType actorType,
            User actorUser,
            String reason,
            String correlationId) {

        recordAudit(savedRefund, null, savedRefund.getRefundStatus(), actorType, actorUser, reason, correlationId);
        if (savedRefund.getRefundStatus() == RefundStatus.PROCESSED) {
            resolveLinkedCompensationIfPresent(savedRefund, "Offline/instant refund recorded as PROCESSED");
            financialPostingService.enqueueForProcessedRefund(savedRefund);
        }
        return savedRefund;
    }

    @Transactional
    public Refund transition(
            Refund refund,
            RefundStatus targetStatus,
            ActorType actorType,
            User actorUser,
            String reason,
            String gatewayRefundId,
            String failureCode,
            String failureReason,
            Instant processedAt) {

        RefundStatus current = refund.getRefundStatus();
        if (current == targetStatus) {
            boolean dirty = false;
            if (gatewayRefundId != null && !gatewayRefundId.isBlank() && refund.getGatewayRefundId() == null) {
                refund.setGatewayRefundId(gatewayRefundId);
                dirty = true;
            }
            if (processedAt != null && targetStatus == RefundStatus.PROCESSED && refund.getProcessedAt() == null) {
                refund.setProcessedAt(processedAt);
                dirty = true;
            }
            return dirty ? refundRepository.save(refund) : refund;
        }

        if (!canTransition(current, targetStatus)) {
            throw new IllegalStateException("Illegal refund status transition from " + current + " to " + targetStatus);
        }

        refund.setRefundStatus(targetStatus);
        if (gatewayRefundId != null && !gatewayRefundId.isBlank()) {
            refund.setGatewayRefundId(gatewayRefundId);
        }
        if (targetStatus == RefundStatus.PROCESSED) {
            refund.setProcessedAt(processedAt != null ? processedAt : Instant.now());
            refund.setFailureCode(null);
            refund.setFailureReason(null);
        } else if (targetStatus == RefundStatus.FAILED || targetStatus == RefundStatus.RECONCILIATION_REQUIRED) {
            if (failureCode != null) {
                refund.setFailureCode(failureCode);
            }
            if (failureReason != null) {
                refund.setFailureReason(failureReason);
            }
        }
        refund.setUpdatedAt(Instant.now());
        Refund saved = refundRepository.save(refund);

        recordAudit(saved, current, targetStatus, actorType, actorUser, reason, saved.getCorrelationReference());

        if (targetStatus == RefundStatus.PROCESSED) {
            resolveLinkedCompensationIfPresent(saved, "Linked refund " + saved.getRefundReference() + " completed at gateway");
            financialPostingService.enqueueForProcessedRefund(saved);
        }

        return saved;
    }

    private void recordAudit(
            Refund refund,
            RefundStatus fromStatus,
            RefundStatus toStatus,
            ActorType actorType,
            User actorUser,
            String reason,
            String correlationId) {

        RefundAuditEvent audit = new RefundAuditEvent();
        audit.setRefund(refund);
        audit.setPreviousStatus(fromStatus != null ? fromStatus.name() : null);
        audit.setNewStatus(toStatus.name());
        audit.setActorType(actorType != null ? actorType : ActorType.SYSTEM);
        audit.setActorUser(actorUser);
        audit.setAmountPaise(refund.getAmountPaise());
        audit.setReason(reason);
        audit.setCorrelationId(correlationId);
        auditEventRepository.save(audit);
    }

    private void resolveLinkedCompensationIfPresent(Refund refund, String notes) {
        if (refund.getCompensation() == null) {
            return;
        }
        PaymentCompensation comp = compensationRepository.findByIdForUpdate(refund.getCompensation().getId()).orElse(null);
        if (comp == null || comp.getStatus() == CompensationStatus.COMPLETED) {
            return;
        }
        Instant now = Instant.now();
        comp.setRefund(refund);
        comp.setStatus(CompensationStatus.COMPLETED);
        comp.setResolvedAt(now);
        comp.setResolutionNotes(notes);
        comp.setUpdatedAt(now);
        compensationRepository.save(comp);
    }
}
