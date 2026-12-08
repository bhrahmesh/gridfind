package com.grydfynd.payment.service;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.payment.entity.PaymentCompensation;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.*;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Executes durable M9A PaymentCompensation requirements via M9B Refunds (100% of excess/late capture,
 * never applying cancellation penalty deductions and never auto re-acquiring inventory).
 */
@Service
public class PaymentCompensationService {

    private final PaymentCompensationRepository compensationRepository;
    private final RefundOrchestrationService refundOrchestrationService;
    private final ReconciliationQueueService reconciliationQueueService;

    public PaymentCompensationService(
            PaymentCompensationRepository compensationRepository,
            RefundOrchestrationService refundOrchestrationService,
            ReconciliationQueueService reconciliationQueueService) {
        this.compensationRepository = compensationRepository;
        this.refundOrchestrationService = refundOrchestrationService;
        this.reconciliationQueueService = reconciliationQueueService;
    }

    public Refund executeCompensation(UUID compensationId, UUID actorUserId, boolean throwIfUnavailable) {
        PaymentCompensation comp = compensationRepository.findByIdWithDetails(compensationId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentCompensation not found: " + compensationId));

        if (comp.getStatus() == CompensationStatus.COMPLETED) {
            return comp.getRefund();
        }

        if (comp.getPaymentRecord().getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
            Refund created = refundOrchestrationService.createAndDispatchCompensationRefund(
                    compensationId, actorUserId, false, false
            );
            // Offline compensation refund requires explicit staff payout confirmation
            reconciliationQueueService.openOrUpdateCase(
                    ReconciliationCaseType.PAYMENT_DISCREPANCY,
                    comp.getTenant(),
                    comp.getBooking(),
                    comp.getPaymentAttempt(),
                    comp.getPaymentRecord(),
                    created,
                    null,
                    null,
                    "Offline compensation refund requires manual payout confirmation (" + comp.getCompensationType() + ")"
            );
            return created;
        }

        return refundOrchestrationService.createAndDispatchCompensationRefund(
                compensationId, actorUserId, true, throwIfUnavailable
        );
    }

    @Transactional
    public PaymentCompensation markResolvedAfterVerifiedRefund(UUID compensationId, String notes) {
        PaymentCompensation comp = compensationRepository.findByIdForUpdate(compensationId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentCompensation not found: " + compensationId));
        if (comp.getStatus() == CompensationStatus.COMPLETED) {
            return comp;
        }
        if (comp.getRefund() == null || comp.getRefund().getRefundStatus() != RefundStatus.PROCESSED) {
            throw new IllegalStateException("Compensation cannot be marked COMPLETED before linked Refund is PROCESSED.");
        }
        Instant now = Instant.now();
        comp.setStatus(CompensationStatus.COMPLETED);
        comp.setResolvedAt(now);
        comp.setResolutionNotes(notes != null ? notes : "Verified refund completed");
        comp.setUpdatedAt(now);
        return compensationRepository.save(comp);
    }
}
