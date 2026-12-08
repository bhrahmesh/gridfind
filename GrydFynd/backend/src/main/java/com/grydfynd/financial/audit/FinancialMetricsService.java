package com.grydfynd.financial.audit;

import com.grydfynd.financial.documents.enums.DocumentJobStatus;
import com.grydfynd.financial.documents.repository.FinancialDocumentJobRepository;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.financial.reconciliation.AccountingReconciliationService;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FinancialMetricsService implements InfoContributor {

    private final FinancialPostingEventRepository postingEventRepository;
    private final FinancialDocumentJobRepository documentJobRepository;
    private final AccountingReconciliationService reconciliationService;

    public FinancialMetricsService(
            FinancialPostingEventRepository postingEventRepository,
            FinancialDocumentJobRepository documentJobRepository,
            AccountingReconciliationService reconciliationService) {
        this.postingEventRepository = postingEventRepository;
        this.documentJobRepository = documentJobRepository;
        this.reconciliationService = reconciliationService;
    }

    public Map<String, Object> snapshot() {
        long pendingPostings = postingEventRepository.countByStatusIn(
                List.of(FinancialPostingStatus.PENDING, FinancialPostingStatus.PROCESSING));
        long failedPostings = postingEventRepository.countByStatusIn(
                List.of(FinancialPostingStatus.FAILED, FinancialPostingStatus.MANUAL_REVIEW));
        Instant oldest = postingEventRepository.findOldestPendingCreatedAt();
        long oldestAge = oldest != null ? Math.max(0L, Duration.between(oldest, Instant.now()).getSeconds()) : 0L;

        long docBacklog = documentJobRepository.countByStatusIn(
                List.of(DocumentJobStatus.PENDING, DocumentJobStatus.PROCESSING));
        long docFailures = documentJobRepository.countByStatusIn(
                List.of(DocumentJobStatus.FAILED, DocumentJobStatus.MANUAL_REVIEW));

        var integrity = reconciliationService.generateIntegrityReport(null, "INR");

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pendingPostingCount", pendingPostings);
        m.put("oldestUnpostedEventAgeSeconds", oldestAge);
        m.put("failedPostingCount", failedPostings);
        m.put("documentGenerationBacklog", docBacklog);
        m.put("documentGenerationFailures", docFailures);
        m.put("trialBalanceBalanced", integrity.trialBalanceBalanced());
        m.put("unpostedRecordedPayments", integrity.unpostedRecordedPaymentCount());
        m.put("unpostedProcessedRefunds", integrity.unpostedProcessedRefundCount());
        m.put("settlementAllocationDiscrepancies", integrity.settlementDiscrepancyCount());
        return m;
    }

    @Override
    public void contribute(Info.Builder builder) {
        builder.withDetail("financialLedger", snapshot());
    }
}
