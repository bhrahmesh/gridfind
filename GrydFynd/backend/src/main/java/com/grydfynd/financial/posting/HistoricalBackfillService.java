package com.grydfynd.financial.posting;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.ledger.entity.FinancialPostingEvent;
import com.grydfynd.financial.ledger.enums.FinancialPostingEventType;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.financial.reconciliation.AccountingReconciliationService;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import com.grydfynd.payment.repository.PaymentCorrectionRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.RefundRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Safe, idempotent historical financial backfill for pre-V11 records.
 * Supports dry-run inventorying without writes and classifies historical records
 * without fabricating historical commission rates, gateway fees, or payouts.
 */
@Service
public class HistoricalBackfillService {

    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final RefundRepository refundRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final FinancialPostingEventRepository eventRepository;
    private final FinancialEventProcessor eventProcessor;
    private final AccountingReconciliationService reconciliationService;
    private final FinancialAuditService auditService;

    public HistoricalBackfillService(
            PaymentRecordRepository paymentRecordRepository,
            PaymentCompensationRepository compensationRepository,
            RefundRepository refundRepository,
            PaymentCorrectionRepository correctionRepository,
            FinancialPostingEventRepository eventRepository,
            FinancialEventProcessor eventProcessor,
            AccountingReconciliationService reconciliationService,
            FinancialAuditService auditService) {
        this.paymentRecordRepository = paymentRecordRepository;
        this.compensationRepository = compensationRepository;
        this.refundRepository = refundRepository;
        this.correctionRepository = correctionRepository;
        this.eventRepository = eventRepository;
        this.eventProcessor = eventProcessor;
        this.reconciliationService = reconciliationService;
        this.auditService = auditService;
    }

    public record BackfillReport(
            boolean dryRun,
            int inventoriedPayments,
            int onlinePaymentsMatched,
            int latePaymentsMatched,
            int offlinePaymentsMatched,
            int processedRefundsMatched,
            int skippedNonFinalRecords,
            int unclassifiedHistoricalCommissionCount,
            int newlyPostedTransactions,
            int newlyMarkedNoopEvents,
            boolean trialBalanceBalancedAfterRun
    ) {}

    @Transactional
    public BackfillReport runBackfill(boolean dryRun, UUID tenantFilter, User actor) {
        List<PaymentRecord> payments = tenantFilter != null
                ? paymentRecordRepository.findAllByTenantIdWithBooking(tenantFilter)
                : paymentRecordRepository.findAll();
        List<Refund> refunds = tenantFilter != null
                ? refundRepository.findAllByTenantIdWithDetails(tenantFilter)
                : refundRepository.findAll();
        List<PaymentCorrection> corrections = tenantFilter != null
                ? correctionRepository.findAllByTenantId(tenantFilter)
                : correctionRepository.findAll();

        int online = 0, late = 0, offline = 0, skipped = 0, unclassified = 0, postedTx = 0, noopCount = 0;

        for (PaymentRecord pr : payments) {
            if (pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
                skipped++;
                continue;
            }
            boolean isLate = pr.isLateCapture() || compensationRepository.findByPaymentRecordId(pr.getId()).isPresent();
            FinancialPostingEventType evType;
            if (pr.getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
                offline++;
                evType = FinancialPostingEventType.PAYMENT_RECORDED_OFFLINE;
            } else if (isLate) {
                late++;
                evType = FinancialPostingEventType.LATE_CAPTURE_UNALLOCATED;
            } else {
                online++;
                unclassified++;
                evType = FinancialPostingEventType.PAYMENT_CAPTURED_ONLINE;
            }

            if (!dryRun) {
                var res = executeIdempotentHistoricalEvent(evType, pr.getId(), pr.getTenant(), pr.getBooking(), pr.getCorrelationId(), true);
                if (res.newlyCompleted()) {
                    if (res.postedTransaction()) postedTx++;
                    else noopCount++;
                }
            }
        }

        int procRefunds = 0;
        for (Refund r : refunds) {
            if (r.getRefundStatus() != RefundStatus.PROCESSED) {
                skipped++;
                continue;
            }
            procRefunds++;
            FinancialPostingEventType evType = (r.getVerificationType() == PaymentVerificationType.STAFF_RECORDED)
                    ? FinancialPostingEventType.REFUND_PROCESSED_OFFLINE
                    : FinancialPostingEventType.REFUND_PROCESSED_GATEWAY;
            if (!dryRun) {
                var res = executeIdempotentHistoricalEvent(evType, r.getId(), r.getTenant(), r.getBooking(), r.getCorrelationReference(), true);
                if (res.newlyCompleted()) {
                    if (res.postedTransaction()) postedTx++;
                    else noopCount++;
                }
            }
        }

        if (!dryRun) {
            for (PaymentCorrection pc : corrections) {
                var res = executeIdempotentHistoricalEvent(
                        FinancialPostingEventType.PAYMENT_CORRECTION_RECORDED,
                        pc.getId(),
                        pc.getTenant(),
                        pc.getBooking(),
                        pc.getCorrelationId(),
                        true
                );
                if (res.newlyCompleted()) {
                    if (res.postedTransaction()) postedTx++;
                    else noopCount++;
                }
            }
            auditService.record(
                    null,
                    "HISTORICAL_BACKFILL",
                    UUID.randomUUID(),
                    "HISTORICAL_BACKFILL_EXECUTED",
                    actor,
                    ActorType.USER,
                    null,
                    "INR",
                    Map.of("newlyPostedTx", postedTx, "newlyMarkedNoop", noopCount, "unclassified", unclassified),
                    null
            );
        }

        boolean balanced = dryRun || reconciliationService.generateIntegrityReport(tenantFilter, "INR").trialBalanceBalanced();
        return new BackfillReport(
                dryRun,
                payments.size(),
                online,
                late,
                offline,
                procRefunds,
                skipped,
                unclassified,
                postedTx,
                noopCount,
                balanced
        );
    }

    private record BackfillItemResult(boolean newlyCompleted, boolean postedTransaction) {}

    private BackfillItemResult executeIdempotentHistoricalEvent(
            FinancialPostingEventType type,
            UUID sourceId,
            com.grydfynd.tenant.entity.Tenant tenant,
            com.grydfynd.booking.entity.BookingDetails booking,
            String correlationId,
            boolean historical) {

        Optional<FinancialPostingEvent> existingOpt =
                eventRepository.findByEventTypeAndSourceIdAndPostingPurpose(type, sourceId, "PRIMARY");
        if (existingOpt.isPresent()) {
            FinancialPostingEvent ev = existingOpt.get();
            if (ev.getStatus() == FinancialPostingStatus.POSTED || ev.getStatus() == FinancialPostingStatus.NOOP) {
                return new BackfillItemResult(false, false);
            }
        }

        FinancialPostingEvent ev = existingOpt.orElseGet(() -> {
            FinancialPostingEvent created = new FinancialPostingEvent();
            created.setEventType(type);
            created.setSourceId(sourceId);
            created.setPostingPurpose("PRIMARY");
            created.setTenant(tenant);
            created.setBooking(booking);
            created.setStatus(FinancialPostingStatus.PENDING);
            created.setCorrelationId(correlationId);
            return eventRepository.saveAndFlush(created);
        });

        FinancialEventProcessor.ProcessingOutcome out = eventProcessor.process(type, sourceId, historical);
        Instant now = Instant.now();
        ev.setStatus(out.postedTransaction() ? FinancialPostingStatus.POSTED : FinancialPostingStatus.NOOP);
        ev.setLedgerTransactionId(out.ledgerTransactionId());
        ev.setPostedAt(now);
        ev.setUpdatedAt(now);
        eventRepository.save(ev);
        return new BackfillItemResult(true, out.postedTransaction());
    }
}
