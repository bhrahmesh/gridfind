package com.grydfynd.financial.settlement;

import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.commission.repository.CommissionSnapshotRepository;
import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.enums.LedgerAccountCode;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.financial.ledger.repository.LedgerEntryRepository;
import com.grydfynd.financial.ledger.service.LedgerAccountService;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import com.grydfynd.financial.settlement.repository.SettlementAccrualRepository;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentCorrectionRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.RefundRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class OwnerFinancialBalanceService {

    private final LedgerAccountService accountService;
    private final LedgerEntryRepository entryRepository;
    private final CommissionSnapshotRepository commissionSnapshotRepository;
    private final SettlementAccrualRepository accrualRepository;
    private final FinancialPostingEventRepository postingEventRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final PaymentCorrectionRepository correctionRepository;
    private final RefundRepository refundRepository;

    public OwnerFinancialBalanceService(
            LedgerAccountService accountService,
            LedgerEntryRepository entryRepository,
            CommissionSnapshotRepository commissionSnapshotRepository,
            SettlementAccrualRepository accrualRepository,
            FinancialPostingEventRepository postingEventRepository,
            PaymentRecordRepository paymentRecordRepository,
            PaymentCorrectionRepository correctionRepository,
            RefundRepository refundRepository) {
        this.accountService = accountService;
        this.entryRepository = entryRepository;
        this.commissionSnapshotRepository = commissionSnapshotRepository;
        this.accrualRepository = accrualRepository;
        this.postingEventRepository = postingEventRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.correctionRepository = correctionRepository;
        this.refundRepository = refundRepository;
    }

    public record OwnerBalanceSummary(
            UUID tenantId,
            String currency,
            long platformCollectedGrossPaise,
            long ownerHeldOfflineNetPaise,
            long unallocatedCustomerFundsPaise,
            long commissionRecognizedPaise,
            long commissionReversedPaise,
            long netCommissionPaise,
            long ownerPayableBalancePaise,
            long ownerCommissionReceivableBalancePaise,
            long pendingEligibilityAccrualPaise,
            long eligibleSettlementPaise,
            long inBatchSettlementPaise,
            long approvedBatchSettlementPaise,
            long unresolvedPostingCount
    ) {}

    @Transactional(readOnly = true)
    public OwnerBalanceSummary computeTenantBalances(UUID tenantId, String currency) {
        String normCurrency = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";
        AccountingBook book = accountService.getDefaultPlatformBook();

        List<LedgerEntryRepository.TenantCodeAggregate> aggs =
                entryRepository.aggregateTenantLedgerTotalsByAccountCode(book.getId(), tenantId, normCurrency);
        Map<String, LedgerEntryRepository.TenantCodeAggregate> byCode = new HashMap<>();
        for (LedgerEntryRepository.TenantCodeAggregate a : aggs) {
            byCode.put(a.getAccountCode(), a);
        }

        long ownerPayableCredits = creditOf(byCode, LedgerAccountCode.OWNER_PAYABLE);
        long ownerPayableDebits = debitOf(byCode, LedgerAccountCode.OWNER_PAYABLE);
        long ownerPayableBalance = ownerPayableCredits - ownerPayableDebits;

        long commRecDebits = debitOf(byCode, LedgerAccountCode.OWNER_COMMISSION_RECEIVABLE);
        long commRecCredits = creditOf(byCode, LedgerAccountCode.OWNER_COMMISSION_RECEIVABLE);
        long ownerCommissionReceivableBalance = commRecDebits - commRecCredits;

        long unallocatedCredits = creditOf(byCode, LedgerAccountCode.CUSTOMER_UNALLOCATED_FUNDS);
        long unallocatedDebits = debitOf(byCode, LedgerAccountCode.CUSTOMER_UNALLOCATED_FUNDS);
        long unallocatedBalance = Math.max(0L, unallocatedCredits - unallocatedDebits);

        long commRevCredits = creditOf(byCode, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE);
        long commRevDebits = debitOf(byCode, LedgerAccountCode.PLATFORM_COMMISSION_REVENUE);
        long netCommission = commRevCredits - commRevDebits;

        long platformCollectedGross = 0L;
        long ownerHeldOfflineNet = 0L;
        List<PaymentRecord> records = paymentRecordRepository.findAllByTenantIdWithBooking(tenantId);
        Map<UUID, Long> correctionSums = new HashMap<>();
        for (PaymentCorrection pc : correctionRepository.findAllByTenantId(tenantId)) {
            correctionSums.merge(pc.getPaymentRecord().getId(), (long) pc.getCorrectionDeltaPaise(), Long::sum);
        }
        Map<UUID, Long> offlineRefundSums = new HashMap<>();
        for (Refund rf : refundRepository.findAllByTenantIdWithDetails(tenantId)) {
            if (rf.getRefundStatus() == RefundStatus.PROCESSED
                    && rf.getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
                offlineRefundSums.merge(rf.getPaymentRecord().getId(), (long) rf.getAmountPaise(), Long::sum);
            }
        }
        for (PaymentRecord pr : records) {
            if (!normCurrency.equalsIgnoreCase(pr.getCurrency())
                    || pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
                continue;
            }
            if (pr.getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
                long net = (long) pr.getAmountPaise()
                        - correctionSums.getOrDefault(pr.getId(), 0L)
                        - offlineRefundSums.getOrDefault(pr.getId(), 0L);
                ownerHeldOfflineNet += net;
            } else if (!pr.isLateCapture()) {
                platformCollectedGross += pr.getAmountPaise();
            }
        }

        // Commission snapshot aggregates
        long snapRecognized = 0L;
        long snapReversed = 0L;
        for (CommissionSnapshot cs : commissionSnapshotRepository
                .findAllByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, 5000))) {
            if (normCurrency.equalsIgnoreCase(cs.getCurrency())) {
                snapRecognized += cs.getRecognizedCommissionPaise();
                snapReversed += cs.getReversedCommissionPaise();
            }
        }
        // Keep authoritative ledger net commission if snapshots differ slightly or confirm parity
        if (commRevCredits > 0 || commRevDebits > 0) {
            snapRecognized = commRevCredits;
            snapReversed = commRevDebits;
        }

        long pendingElig = accrualRepository.sumNetByTenantCurrencyAndStatus(
                tenantId, normCurrency, SettlementEligibilityStatus.PENDING_ELIGIBILITY);
        long eligible = accrualRepository.sumNetByTenantCurrencyAndStatus(
                tenantId, normCurrency, SettlementEligibilityStatus.ELIGIBLE);
        long inBatch = accrualRepository.sumNetByTenantCurrencyAndStatus(
                tenantId, normCurrency, SettlementEligibilityStatus.IN_BATCH);
        long approvedBatch = accrualRepository.sumNetByTenantCurrencyAndStatus(
                tenantId, normCurrency, SettlementEligibilityStatus.APPROVED_BATCH);

        long unresolved = postingEventRepository.searchEvents(tenantId, null, PageRequest.of(0, 500))
                .stream()
                .filter(e -> e.getStatus() == FinancialPostingStatus.PENDING
                        || e.getStatus() == FinancialPostingStatus.PROCESSING
                        || e.getStatus() == FinancialPostingStatus.FAILED
                        || e.getStatus() == FinancialPostingStatus.MANUAL_REVIEW)
                .count();

        return new OwnerBalanceSummary(
                tenantId,
                normCurrency,
                platformCollectedGross,
                ownerHeldOfflineNet,
                unallocatedBalance,
                snapRecognized,
                snapReversed,
                netCommission,
                ownerPayableBalance,
                ownerCommissionReceivableBalance,
                pendingElig,
                eligible,
                inBatch,
                approvedBatch,
                unresolved
        );
    }

    private static long debitOf(Map<String, LedgerEntryRepository.TenantCodeAggregate> byCode, LedgerAccountCode code) {
        LedgerEntryRepository.TenantCodeAggregate a = byCode.get(code.name());
        return a != null ? a.getDebitPaise() : 0L;
    }

    private static long creditOf(Map<String, LedgerEntryRepository.TenantCodeAggregate> byCode, LedgerAccountCode code) {
        LedgerEntryRepository.TenantCodeAggregate a = byCode.get(code.name());
        return a != null ? a.getCreditPaise() : 0L;
    }
}
