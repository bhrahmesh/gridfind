package com.grydfynd.financial.posting;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.commission.CommissionCalculationService;
import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.documents.DocumentGenerationService;
import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.entity.LedgerAccount;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.ledger.enums.EntryDirection;
import com.grydfynd.financial.ledger.enums.LedgerAccountCode;
import com.grydfynd.financial.ledger.enums.LedgerTransactionType;
import com.grydfynd.financial.ledger.service.LedgerAccountService;
import com.grydfynd.financial.ledger.service.LedgerPostingEngine;
import com.grydfynd.financial.settlement.SettlementAccrualService;
import com.grydfynd.inventory.enums.ReservationStatus;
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
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class FinancialEventProcessor {

    public record ProcessingOutcome(
            boolean completed,
            boolean postedTransaction,
            UUID ledgerTransactionId,
            String note
    ) {}

    private final LedgerAccountService accountService;
    private final LedgerPostingEngine postingEngine;
    private final CommissionCalculationService commissionService;
    private final SettlementAccrualService settlementAccrualService;
    private final DocumentGenerationService documentGenerationService;
    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final RefundRepository refundRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final FinancialAuditService auditService;

    public FinancialEventProcessor(
            LedgerAccountService accountService,
            LedgerPostingEngine postingEngine,
            CommissionCalculationService commissionService,
            SettlementAccrualService settlementAccrualService,
            DocumentGenerationService documentGenerationService,
            PaymentRecordRepository paymentRecordRepository,
            PaymentCompensationRepository compensationRepository,
            RefundRepository refundRepository,
            PaymentCorrectionRepository correctionRepository,
            FinancialAuditService auditService) {
        this.accountService = accountService;
        this.postingEngine = postingEngine;
        this.commissionService = commissionService;
        this.settlementAccrualService = settlementAccrualService;
        this.documentGenerationService = documentGenerationService;
        this.paymentRecordRepository = paymentRecordRepository;
        this.compensationRepository = compensationRepository;
        this.refundRepository = refundRepository;
        this.correctionRepository = correctionRepository;
        this.auditService = auditService;
    }

    @Transactional
    public ProcessingOutcome process(
            com.grydfynd.financial.ledger.enums.FinancialPostingEventType eventType,
            UUID sourceId,
            boolean historicalBackfill) {
        return switch (eventType) {
            case PAYMENT_CAPTURED_ONLINE -> processOnlinePaymentCapture(sourceId, historicalBackfill);
            case LATE_CAPTURE_UNALLOCATED -> processLateOrUnallocatedCapture(sourceId);
            case PAYMENT_RECORDED_OFFLINE -> processOfflinePayment(sourceId, historicalBackfill);
            case REFUND_PROCESSED_GATEWAY -> processGatewayRefund(sourceId);
            case REFUND_PROCESSED_OFFLINE -> processOfflineRefund(sourceId);
            case PAYMENT_CORRECTION_RECORDED -> processPaymentCorrection(sourceId);
            case COMMISSION_RECOGNIZE, COMMISSION_REVERSE ->
                    new ProcessingOutcome(true, false, null, "Handled inline by source workflow");
        };
    }

    private ProcessingOutcome processOnlinePaymentCapture(UUID paymentRecordId, boolean historicalBackfill) {
        PaymentRecord pr = paymentRecordRepository.findById(paymentRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found: " + paymentRecordId));
        if (pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
            return new ProcessingOutcome(true, false, null, "PaymentRecord not RECORDED");
        }
        if (pr.isLateCapture() || compensationRepository.findByPaymentRecordId(pr.getId()).isPresent()) {
            return processLateOrUnallocatedCapture(paymentRecordId);
        }

        AccountingBook book = accountService.getDefaultPlatformBook();
        Tenant tenant = pr.getTenant();
        BookingDetails booking = pr.getBooking();
        String currency = pr.getCurrency();
        Instant effectiveAt = pr.getCapturedAt() != null ? pr.getCapturedAt() : pr.getReceivedAt();

        LedgerAccount clearing = accountService.resolvePlatformAccount(book, LedgerAccountCode.GATEWAY_CLEARING, currency);
        LedgerAccount ownerPayable = accountService.resolveTenantAccount(book, tenant, LedgerAccountCode.OWNER_PAYABLE, currency);

        LedgerTransaction captureTx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                book,
                tenant,
                LedgerTransactionType.PAYMENT_CAPTURE,
                "PAYMENT_RECORD",
                pr.getId(),
                "PRIMARY",
                1,
                booking,
                pr,
                null,
                null,
                currency,
                "Verified online payment capture for booking " + booking.getBookingReference(),
                effectiveAt,
                null,
                ActorType.SYSTEM,
                pr.getCorrelationId(),
                List.of(
                        new LedgerPostingEngine.EntryLine(clearing, EntryDirection.DEBIT, pr.getAmountPaise(), "Gateway clearing capture"),
                        new LedgerPostingEngine.EntryLine(ownerPayable, EntryDirection.CREDIT, pr.getAmountPaise(), "Owner payable obligation")
                )
        ));

        CommissionSnapshot snapshot = commissionService.ensureSnapshotForPayment(pr, historicalBackfill);
        long recognizedCommission = 0L;
        if (!historicalBackfill && snapshot.getCommissionAmountPaise() > 0 && shouldRecognizeNow(snapshot, booking)) {
            long delta = snapshot.getCommissionAmountPaise() - snapshot.getRecognizedCommissionPaise();
            if (delta > 0) {
                LedgerAccount commRevenue = accountService.resolvePlatformAccount(book, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE, currency);
                postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                        book,
                        tenant,
                        LedgerTransactionType.COMMISSION_RECOGNITION,
                        "PAYMENT_RECORD",
                        pr.getId(),
                        "COMMISSION",
                        1,
                        booking,
                        pr,
                        null,
                        null,
                        currency,
                        "Platform commission recognition (" + snapshot.getRateBasisPoints() + " bps) on " + booking.getBookingReference(),
                        effectiveAt,
                        null,
                        ActorType.SYSTEM,
                        pr.getCorrelationId(),
                        List.of(
                                new LedgerPostingEngine.EntryLine(ownerPayable, EntryDirection.DEBIT, delta, "Commission deducted from owner payable"),
                                new LedgerPostingEngine.EntryLine(commRevenue, EntryDirection.CREDIT, delta, "Platform commission revenue")
                        )
                ));
                commissionService.markCommissionRecognized(snapshot, delta, null, ActorType.SYSTEM, pr.getCorrelationId());
                recognizedCommission = snapshot.getRecognizedCommissionPaise();
            } else {
                recognizedCommission = snapshot.getRecognizedCommissionPaise();
            }
        }

        settlementAccrualService.createOrGetForOnlineCapture(pr, captureTx, recognizedCommission);
        documentGenerationService.enqueuePaymentReceipt(pr);
        return new ProcessingOutcome(true, true, captureTx.getId(), "Online payment posted");
    }

    private ProcessingOutcome processLateOrUnallocatedCapture(UUID paymentRecordId) {
        PaymentRecord pr = paymentRecordRepository.findById(paymentRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found: " + paymentRecordId));
        AccountingBook book = accountService.getDefaultPlatformBook();
        Tenant tenant = pr.getTenant();
        BookingDetails booking = pr.getBooking();
        String currency = pr.getCurrency();
        Instant effectiveAt = pr.getCapturedAt() != null ? pr.getCapturedAt() : pr.getReceivedAt();

        LedgerAccount clearing = accountService.resolvePlatformAccount(book, LedgerAccountCode.GATEWAY_CLEARING, currency);
        LedgerAccount unallocated = accountService.resolveTenantAccount(book, tenant, LedgerAccountCode.CUSTOMER_UNALLOCATED_FUNDS, currency);

        LedgerTransaction tx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                book,
                tenant,
                LedgerTransactionType.LATE_UNALLOCATED_CAPTURE,
                "PAYMENT_RECORD",
                pr.getId(),
                "PRIMARY",
                1,
                booking,
                pr,
                null,
                null,
                currency,
                "Late/unallocated captured funds held for customer refund on " + booking.getBookingReference(),
                effectiveAt,
                null,
                ActorType.SYSTEM,
                pr.getCorrelationId(),
                List.of(
                        new LedgerPostingEngine.EntryLine(clearing, EntryDirection.DEBIT, pr.getAmountPaise(), "Gateway clearing unallocated capture"),
                        new LedgerPostingEngine.EntryLine(unallocated, EntryDirection.CREDIT, pr.getAmountPaise(), "Customer unallocated funds liability")
                )
        ));

        commissionService.ensureSnapshotForPayment(pr, false);
        documentGenerationService.enqueuePaymentReceipt(pr);
        return new ProcessingOutcome(true, true, tx.getId(), "Late/unallocated capture posted");
    }

    private ProcessingOutcome processOfflinePayment(UUID paymentRecordId, boolean historicalBackfill) {
        PaymentRecord pr = paymentRecordRepository.findById(paymentRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentRecord not found: " + paymentRecordId));
        if (pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
            return new ProcessingOutcome(true, false, null, "PaymentRecord not RECORDED");
        }

        CommissionSnapshot snapshot = commissionService.ensureSnapshotForPayment(pr, historicalBackfill);
        LedgerTransaction postedTx = null;
        if (!historicalBackfill && snapshot.getCommissionAmountPaise() > 0 && shouldRecognizeNow(snapshot, pr.getBooking())) {
            long delta = snapshot.getCommissionAmountPaise() - snapshot.getRecognizedCommissionPaise();
            if (delta > 0) {
                AccountingBook book = accountService.getDefaultPlatformBook();
                Tenant tenant = pr.getTenant();
                String currency = pr.getCurrency();
                LedgerAccount receivable = accountService.resolveTenantAccount(book, tenant, LedgerAccountCode.OWNER_COMMISSION_RECEIVABLE, currency);
                LedgerAccount commRevenue = accountService.resolvePlatformAccount(book, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE, currency);

                postedTx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                        book,
                        tenant,
                        LedgerTransactionType.COMMISSION_RECEIVABLE,
                        "PAYMENT_RECORD",
                        pr.getId(),
                        "COMMISSION_RECEIVABLE",
                        1,
                        pr.getBooking(),
                        pr,
                        null,
                        null,
                        currency,
                        "Commission receivable on owner-held offline collection " + pr.getBooking().getBookingReference(),
                        pr.getReceivedAt(),
                        null,
                        ActorType.SYSTEM,
                        pr.getCorrelationId(),
                        List.of(
                                new LedgerPostingEngine.EntryLine(receivable, EntryDirection.DEBIT, delta, "Owner commission receivable"),
                                new LedgerPostingEngine.EntryLine(commRevenue, EntryDirection.CREDIT, delta, "Platform commission revenue (offline)")
                        )
                ));
                commissionService.markCommissionRecognized(snapshot, delta, null, ActorType.SYSTEM, pr.getCorrelationId());
            }
        } else {
            auditService.record(
                    pr.getTenant(),
                    "PAYMENT_RECORD",
                    pr.getId(),
                    "OFFLINE_COLLECTION_NOOP_PLATFORM_LEDGER",
                    null,
                    ActorType.SYSTEM,
                    (long) pr.getAmountPaise(),
                    pr.getCurrency(),
                    Map.of("verificationType", pr.getVerificationType().name(), "reason", "Owner-held funds; zero platform cash posting"),
                    pr.getCorrelationId()
            );
        }

        documentGenerationService.enqueuePaymentReceipt(pr);
        return new ProcessingOutcome(
                true,
                postedTx != null,
                postedTx != null ? postedTx.getId() : null,
                postedTx != null ? "Offline commission receivable posted" : "Offline collection recorded (owner-held NOOP)"
        );
    }

    private ProcessingOutcome processGatewayRefund(UUID refundId) {
        Refund refund = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (refund.getRefundStatus() != RefundStatus.PROCESSED) {
            return new ProcessingOutcome(true, false, null, "Refund not PROCESSED; skipping accounting settlement");
        }

        AccountingBook book = accountService.getDefaultPlatformBook();
        Tenant tenant = refund.getTenant();
        BookingDetails booking = refund.getBooking();
        PaymentRecord pr = refund.getPaymentRecord();
        String currency = refund.getCurrency();
        Instant effectiveAt = refund.getProcessedAt() != null ? refund.getProcessedAt() : Instant.now();

        LedgerAccount clearing = accountService.resolvePlatformAccount(book, LedgerAccountCode.GATEWAY_CLEARING, currency);
        boolean isCompensation = refund.getCompensation() != null || pr.isLateCapture();

        LedgerTransaction mainTx;
        if (isCompensation) {
            LedgerAccount unallocated = accountService.resolveTenantAccount(book, tenant, LedgerAccountCode.CUSTOMER_UNALLOCATED_FUNDS, currency);
            mainTx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                    book,
                    tenant,
                    LedgerTransactionType.COMPENSATION_REFUND,
                    "REFUND",
                    refund.getId(),
                    "PRIMARY",
                    1,
                    booking,
                    pr,
                    refund,
                    null,
                    currency,
                    "Compensation refund settled (" + refund.getRefundReference() + ")",
                    effectiveAt,
                    null,
                    ActorType.SYSTEM,
                    refund.getCorrelationReference(),
                    List.of(
                            new LedgerPostingEngine.EntryLine(unallocated, EntryDirection.DEBIT, refund.getAmountPaise(), "Settle unallocated customer refund"),
                            new LedgerPostingEngine.EntryLine(clearing, EntryDirection.CREDIT, refund.getAmountPaise(), "Gateway refund clearing disbursement")
                    )
            ));
        } else {
            LedgerAccount ownerPayable = accountService.resolveTenantAccount(book, tenant, LedgerAccountCode.OWNER_PAYABLE, currency);
            CommissionSnapshot snapshot = commissionService.ensureSnapshotForPayment(pr, false);
            long cumulativeRefunded = computeCumulativeProcessedRefundPaise(pr.getId(), refund.getId());
            long reversalDelta = commissionService.computeReversalDeltaPaise(snapshot, cumulativeRefunded);

            if (reversalDelta > 0L) {
                LedgerAccount commRevenue = accountService.resolvePlatformAccount(book, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE, currency);
                postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                        book,
                        tenant,
                        LedgerTransactionType.COMMISSION_REVERSAL,
                        "REFUND",
                        refund.getId(),
                        "COMMISSION_REVERSAL",
                        1,
                        booking,
                        pr,
                        refund,
                        null,
                        currency,
                        "Proportional commission reversal on refund " + refund.getRefundReference(),
                        effectiveAt,
                        null,
                        ActorType.SYSTEM,
                        refund.getCorrelationReference(),
                        List.of(
                                new LedgerPostingEngine.EntryLine(commRevenue, EntryDirection.DEBIT, reversalDelta, "Commission revenue reversal"),
                                new LedgerPostingEngine.EntryLine(ownerPayable, EntryDirection.CREDIT, reversalDelta, "Credit commission back to owner payable")
                        )
                ));
                commissionService.recordCommissionReversal(snapshot, reversalDelta, null, ActorType.SYSTEM, refund.getCorrelationReference());
            }

            mainTx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                    book,
                    tenant,
                    LedgerTransactionType.REFUND_SETTLEMENT,
                    "REFUND",
                    refund.getId(),
                    "PRIMARY",
                    1,
                    booking,
                    pr,
                    refund,
                    null,
                    currency,
                    "Processed gateway refund " + refund.getRefundReference() + " for " + booking.getBookingReference(),
                    effectiveAt,
                    null,
                    ActorType.SYSTEM,
                    refund.getCorrelationReference(),
                    List.of(
                            new LedgerPostingEngine.EntryLine(ownerPayable, EntryDirection.DEBIT, refund.getAmountPaise(), "Reduce owner payable for customer refund"),
                            new LedgerPostingEngine.EntryLine(clearing, EntryDirection.CREDIT, refund.getAmountPaise(), "Gateway refund clearing settlement")
                    )
            ));

            settlementAccrualService.applyRefundAdjustment(pr.getId(), refund.getAmountPaise(), reversalDelta);
        }

        documentGenerationService.enqueueRefundReceipt(refund);
        return new ProcessingOutcome(true, true, mainTx.getId(), "Gateway refund posted");
    }

    private ProcessingOutcome processOfflineRefund(UUID refundId) {
        Refund refund = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (refund.getRefundStatus() != RefundStatus.PROCESSED) {
            return new ProcessingOutcome(true, false, null, "Offline refund not PROCESSED");
        }
        PaymentRecord pr = refund.getPaymentRecord();
        CommissionSnapshot snapshot = commissionService.ensureSnapshotForPayment(pr, false);
        LedgerTransaction tx = null;

        if (snapshot.getRecognizedCommissionPaise() > 0) {
            long cumulativeOfflineReduction = computeCumulativeProcessedRefundPaise(pr.getId(), refund.getId())
                    + correctionRepository.sumCorrectionsByPaymentRecordId(pr.getId());
            long reversalDelta = commissionService.computeReversalDeltaPaise(snapshot, cumulativeOfflineReduction);
            if (reversalDelta > 0) {
                AccountingBook book = accountService.getDefaultPlatformBook();
                LedgerAccount commRevenue = accountService.resolvePlatformAccount(book, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE, refund.getCurrency());
                LedgerAccount receivable = accountService.resolveTenantAccount(book, refund.getTenant(), LedgerAccountCode.OWNER_COMMISSION_RECEIVABLE, refund.getCurrency());
                tx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                        book,
                        refund.getTenant(),
                        LedgerTransactionType.COMMISSION_REVERSAL,
                        "REFUND",
                        refund.getId(),
                        "OFFLINE_COMMISSION_REVERSAL",
                        1,
                        refund.getBooking(),
                        pr,
                        refund,
                        null,
                        refund.getCurrency(),
                        "Offline refund commission receivable adjustment (" + refund.getRefundReference() + ")",
                        refund.getProcessedAt() != null ? refund.getProcessedAt() : Instant.now(),
                        null,
                        ActorType.SYSTEM,
                        refund.getCorrelationReference(),
                        List.of(
                                new LedgerPostingEngine.EntryLine(commRevenue, EntryDirection.DEBIT, reversalDelta, "Commission revenue reversal (offline)"),
                                new LedgerPostingEngine.EntryLine(receivable, EntryDirection.CREDIT, reversalDelta, "Reduce owner commission receivable")
                        )
                ));
                commissionService.recordCommissionReversal(snapshot, reversalDelta, null, ActorType.SYSTEM, refund.getCorrelationReference());
            }
        }

        documentGenerationService.enqueueRefundReceipt(refund);
        return new ProcessingOutcome(
                true,
                tx != null,
                tx != null ? tx.getId() : null,
                tx != null ? "Offline refund commission reversal posted" : "Offline refund recorded (owner-held NOOP)"
        );
    }

    private ProcessingOutcome processPaymentCorrection(UUID correctionId) {
        PaymentCorrection pc = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new ResourceNotFoundException("PaymentCorrection not found: " + correctionId));
        PaymentRecord pr = pc.getPaymentRecord();
        if (pr.getVerificationType() != PaymentVerificationType.STAFF_RECORDED) {
            throw new IllegalStateException("PaymentCorrection only applies to STAFF_RECORDED records.");
        }

        CommissionSnapshot snapshot = commissionService.ensureSnapshotForPayment(pr, false);
        LedgerTransaction tx = null;
        if (snapshot.getRecognizedCommissionPaise() > 0) {
            long cumulativeReduction = correctionRepository.sumCorrectionsByPaymentRecordId(pr.getId())
                    + refundRepository.sumProcessedRefundsByPaymentRecordId(pr.getId());
            long reversalDelta = commissionService.computeReversalDeltaPaise(snapshot, cumulativeReduction);
            if (reversalDelta > 0) {
                AccountingBook book = accountService.getDefaultPlatformBook();
                LedgerAccount commRevenue = accountService.resolvePlatformAccount(book, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE, pc.getCurrency());
                LedgerAccount receivable = accountService.resolveTenantAccount(book, pc.getTenant(), LedgerAccountCode.OWNER_COMMISSION_RECEIVABLE, pc.getCurrency());
                tx = postingEngine.postBalancedTransaction(new LedgerPostingEngine.PostCommand(
                        book,
                        pc.getTenant(),
                        LedgerTransactionType.PAYMENT_CORRECTION_ADJUSTMENT,
                        "PAYMENT_CORRECTION",
                        pc.getId(),
                        "PRIMARY",
                        1,
                        pc.getBooking(),
                        pr,
                        null,
                        pc,
                        pc.getCurrency(),
                        "Commission receivable adjustment for offline payment correction: " + pc.getReason(),
                        pc.getCreatedAt(),
                        pc.getCorrectedByUser(),
                        ActorType.USER,
                        pc.getCorrelationId(),
                        List.of(
                                new LedgerPostingEngine.EntryLine(commRevenue, EntryDirection.DEBIT, reversalDelta, "Commission adjustment on correction"),
                                new LedgerPostingEngine.EntryLine(receivable, EntryDirection.CREDIT, reversalDelta, "Reduce owner commission receivable")
                        )
                ));
                commissionService.recordCommissionReversal(snapshot, reversalDelta, pc.getCorrectedByUser(), ActorType.USER, pc.getCorrelationId());
            }
        }

        auditService.record(
                pc.getTenant(),
                "PAYMENT_CORRECTION",
                pc.getId(),
                "PAYMENT_CORRECTION_ACCOUNTED",
                pc.getCorrectedByUser(),
                ActorType.USER,
                (long) pc.getCorrectionDeltaPaise(),
                pc.getCurrency(),
                Map.of("paymentRecordId", pr.getId().toString(), "reason", pc.getReason()),
                pc.getCorrelationId()
        );
        return new ProcessingOutcome(
                true,
                tx != null,
                tx != null ? tx.getId() : null,
                tx != null ? "Payment correction commission adjustment posted" : "Payment correction recorded (owner-held NOOP)"
        );
    }

    private long computeCumulativeProcessedRefundPaise(UUID paymentRecordId, UUID currentRefundId) {
        long sum = 0L;
        for (Refund r : refundRepository.findAllByPaymentRecordIdOrderByCreatedAtAsc(paymentRecordId)) {
            if (r.getRefundStatus() == RefundStatus.PROCESSED) {
                sum += r.getAmountPaise();
            }
            if (r.getId().equals(currentRefundId)) {
                break;
            }
        }
        return sum;
    }

    private static boolean shouldRecognizeNow(CommissionSnapshot snapshot, BookingDetails booking) {
        if (snapshot.getRecognitionEvent() == CommissionRecognitionEvent.ON_CAPTURE) {
            return true;
        }
        ReservationStatus status = booking.getReservation().getReservationStatus();
        if (snapshot.getRecognitionEvent() == CommissionRecognitionEvent.ON_BOOKING_CONFIRMED) {
            return status == ReservationStatus.CONFIRMED;
        }
        if (snapshot.getRecognitionEvent() == CommissionRecognitionEvent.ON_BOOKING_COMPLETED) {
            return status == ReservationStatus.CONFIRMED && Instant.now().isAfter(booking.getReservation().getEndTime());
        }
        return false;
    }
}
