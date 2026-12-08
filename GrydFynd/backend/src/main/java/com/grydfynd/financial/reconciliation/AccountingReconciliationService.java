package com.grydfynd.financial.reconciliation;

import com.grydfynd.financial.documents.enums.DocumentJobStatus;
import com.grydfynd.financial.documents.repository.FinancialDocumentJobRepository;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.financial.ledger.service.TrialBalanceService;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.RefundRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AccountingReconciliationService {

    private final TrialBalanceService trialBalanceService;
    private final FinancialPostingEventRepository postingEventRepository;
    private final FinancialDocumentJobRepository documentJobRepository;
    private final JdbcTemplate jdbcTemplate;

    public AccountingReconciliationService(
            TrialBalanceService trialBalanceService,
            FinancialPostingEventRepository postingEventRepository,
            FinancialDocumentJobRepository documentJobRepository,
            JdbcTemplate jdbcTemplate) {
        this.trialBalanceService = trialBalanceService;
        this.postingEventRepository = postingEventRepository;
        this.documentJobRepository = documentJobRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AccountingIntegrityReport(
            String currency,
            boolean trialBalanceBalanced,
            long trialBalanceDifferencePaise,
            long unbalancedTransactionCount,
            long pendingPostingEventCount,
            long failedPostingEventCount,
            long oldestUnpostedEventAgeSeconds,
            long unpostedRecordedPaymentCount,
            long unpostedProcessedRefundCount,
            long pendingDocumentJobCount,
            long failedDocumentJobCount,
            long commissionDiscrepancyCount,
            long settlementDiscrepancyCount,
            boolean clean
    ) {}

    @Transactional(readOnly = true)
    public AccountingIntegrityReport generateIntegrityReport(UUID tenantId, String currency) {
        String normCurrency = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";
        TrialBalanceService.TrialBalanceReport tb = trialBalanceService.generateTrialBalance(tenantId, normCurrency, null, null);

        String tenantStr = tenantId != null ? tenantId.toString() : null;
        Long unbalancedTxCount = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM (
                SELECT lt.id
                FROM ledger_transactions lt
                LEFT JOIN ledger_entries le ON le.ledger_transaction_id = lt.id
                WHERE lt.status = 'POSTED'
                  AND (?::uuid IS NULL OR lt.tenant_id = ?::uuid)
                GROUP BY lt.id
                HAVING COUNT(le.id) < 2
                   OR COALESCE(SUM(CASE WHEN le.entry_direction='DEBIT' THEN le.amount_paise ELSE 0 END), 0)
                      <> COALESCE(SUM(CASE WHEN le.entry_direction='CREDIT' THEN le.amount_paise ELSE 0 END), 0)
            ) sub
            """, Long.class, tenantStr, tenantStr);

        Long pendingPostingsQ = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM financial_posting_events fpe
            WHERE fpe.status IN ('PENDING', 'PROCESSING')
              AND (?::uuid IS NULL OR fpe.tenant_id = ?::uuid)
            """, Long.class, tenantStr, tenantStr);
        Long failedPostingsQ = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM financial_posting_events fpe
            WHERE fpe.status IN ('FAILED', 'MANUAL_REVIEW')
              AND (?::uuid IS NULL OR fpe.tenant_id = ?::uuid)
            """, Long.class, tenantStr, tenantStr);
        long pendingPostings = pendingPostingsQ != null ? pendingPostingsQ : 0L;
        long failedPostings = failedPostingsQ != null ? failedPostingsQ : 0L;

        Instant oldest = postingEventRepository.findOldestPendingCreatedAt();
        long oldestAge = oldest != null ? Math.max(0L, Duration.between(oldest, Instant.now()).getSeconds()) : 0L;

        Long unpostedPayments = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM payment_records pr
            WHERE pr.payment_record_status = ?
              AND (?::uuid IS NULL OR pr.tenant_id = ?::uuid)
              AND NOT EXISTS (
                  SELECT 1 FROM financial_posting_events fpe
                  WHERE fpe.source_id = pr.id
                    AND fpe.event_type IN ('PAYMENT_CAPTURED_ONLINE', 'PAYMENT_RECORDED_OFFLINE', 'LATE_CAPTURE_UNALLOCATED')
                    AND fpe.status IN ('POSTED', 'NOOP')
              )
            """, Long.class, PaymentRecordStatus.RECORDED.name(), tenantStr, tenantStr);

        Long unpostedRefunds = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM refunds r
            WHERE r.refund_status = ?
              AND (?::uuid IS NULL OR r.tenant_id = ?::uuid)
              AND NOT EXISTS (
                  SELECT 1 FROM financial_posting_events fpe
                  WHERE fpe.source_id = r.id
                    AND fpe.event_type IN ('REFUND_PROCESSED_GATEWAY', 'REFUND_PROCESSED_OFFLINE')
                    AND fpe.status IN ('POSTED', 'NOOP')
              )
            """, Long.class, RefundStatus.PROCESSED.name(), tenantStr, tenantStr);

        Long commDiscrepancies = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM commission_snapshots cs
            WHERE (?::uuid IS NULL OR cs.tenant_id = ?::uuid)
              AND (cs.reversed_commission_paise > cs.recognized_commission_paise
               OR (cs.recognized_commission_paise > 0 AND cs.status = 'ESTIMATED'))
            """, Long.class, tenantStr, tenantStr);

        Long settlementDiscrepancies = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM settlement_accruals sa
            WHERE (?::uuid IS NULL OR sa.tenant_id = ?::uuid)
              AND sa.eligibility_status = 'IN_BATCH'
              AND NOT EXISTS (
                  SELECT 1 FROM settlement_batch_items sbi
                  WHERE sbi.settlement_accrual_id = sa.id AND sbi.active = TRUE
              )
            """, Long.class, tenantStr, tenantStr);

        Long pendingDocsQ = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM financial_document_jobs fdj
            WHERE fdj.status IN ('PENDING', 'PROCESSING')
              AND (?::uuid IS NULL OR fdj.tenant_id = ?::uuid)
            """, Long.class, tenantStr, tenantStr);
        Long failedDocsQ = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM financial_document_jobs fdj
            WHERE fdj.status IN ('FAILED', 'MANUAL_REVIEW')
              AND (?::uuid IS NULL OR fdj.tenant_id = ?::uuid)
            """, Long.class, tenantStr, tenantStr);
        long pendingDocs = pendingDocsQ != null ? pendingDocsQ : 0L;
        long failedDocs = failedDocsQ != null ? failedDocsQ : 0L;

        long unbalanced = unbalancedTxCount != null ? unbalancedTxCount : 0L;
        long unpPay = unpostedPayments != null ? unpostedPayments : 0L;
        long unpRef = unpostedRefunds != null ? unpostedRefunds : 0L;
        long commDisc = commDiscrepancies != null ? commDiscrepancies : 0L;
        long settDisc = settlementDiscrepancies != null ? settlementDiscrepancies : 0L;

        boolean clean = tb.balanced()
                && unbalanced == 0
                && failedPostings == 0
                && unpPay == 0
                && unpRef == 0
                && failedDocs == 0
                && commDisc == 0
                && settDisc == 0;

        return new AccountingIntegrityReport(
                normCurrency,
                tb.balanced(),
                tb.closingDifferencePaise(),
                unbalanced,
                pendingPostings,
                failedPostings,
                oldestAge,
                unpPay,
                unpRef,
                pendingDocs,
                failedDocs,
                commDisc,
                settDisc,
                clean
        );
    }
}
