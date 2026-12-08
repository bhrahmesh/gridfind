package com.grydfynd.financial.api;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialMetricsService;
import com.grydfynd.financial.commission.CommissionPolicyService;
import com.grydfynd.financial.commission.enums.ApplicablePaymentSources;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.commission.enums.RefundReversalPolicy;
import com.grydfynd.financial.documents.DocumentGenerationService;
import com.grydfynd.financial.documents.DocumentGenerationWorker;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.repository.FinancialDocumentRepository;
import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.entity.LedgerEntry;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.ledger.enums.FinancialPostingStatus;
import com.grydfynd.financial.ledger.enums.LedgerTransactionType;
import com.grydfynd.financial.ledger.repository.FinancialPostingEventRepository;
import com.grydfynd.financial.ledger.repository.LedgerEntryRepository;
import com.grydfynd.financial.ledger.repository.LedgerTransactionRepository;
import com.grydfynd.financial.ledger.service.LedgerAccountService;
import com.grydfynd.financial.ledger.service.TrialBalanceService;
import com.grydfynd.financial.posting.FinancialPostingService;
import com.grydfynd.financial.posting.FinancialPostingWorker;
import com.grydfynd.financial.posting.HistoricalBackfillService;
import com.grydfynd.financial.reconciliation.AccountingReconciliationService;
import com.grydfynd.financial.settlement.SettlementAccrualService;
import com.grydfynd.financial.settlement.SettlementBatchService;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.financial.settlement.entity.SettlementBatchItem;
import com.grydfynd.financial.settlement.repository.SettlementBatchItemRepository;
import com.grydfynd.financial.settlement.repository.SettlementBatchRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/admin/finance")
public class FinancialAdminController {

    private final TenantAccessService tenantAccessService;
    private final LedgerAccountService accountService;
    private final LedgerTransactionRepository txRepository;
    private final LedgerEntryRepository entryRepository;
    private final FinancialPostingEventRepository postingEventRepository;
    private final FinancialPostingService postingService;
    private final FinancialPostingWorker postingWorker;
    private final TrialBalanceService trialBalanceService;
    private final AccountingReconciliationService reconciliationService;
    private final FinancialMetricsService metricsService;
    private final CommissionPolicyService commissionPolicyService;
    private final SettlementAccrualService settlementAccrualService;
    private final SettlementBatchService settlementBatchService;
    private final SettlementBatchRepository batchRepository;
    private final SettlementBatchItemRepository batchItemRepository;
    private final DocumentGenerationService documentGenerationService;
    private final DocumentGenerationWorker documentGenerationWorker;
    private final FinancialDocumentRepository documentRepository;
    private final HistoricalBackfillService historicalBackfillService;

    @PersistenceContext
    private EntityManager entityManager;

    public FinancialAdminController(
            TenantAccessService tenantAccessService,
            LedgerAccountService accountService,
            LedgerTransactionRepository txRepository,
            LedgerEntryRepository entryRepository,
            FinancialPostingEventRepository postingEventRepository,
            FinancialPostingService postingService,
            FinancialPostingWorker postingWorker,
            TrialBalanceService trialBalanceService,
            AccountingReconciliationService reconciliationService,
            FinancialMetricsService metricsService,
            CommissionPolicyService commissionPolicyService,
            SettlementAccrualService settlementAccrualService,
            SettlementBatchService settlementBatchService,
            SettlementBatchRepository batchRepository,
            SettlementBatchItemRepository batchItemRepository,
            DocumentGenerationService documentGenerationService,
            DocumentGenerationWorker documentGenerationWorker,
            FinancialDocumentRepository documentRepository,
            HistoricalBackfillService historicalBackfillService) {
        this.tenantAccessService = tenantAccessService;
        this.accountService = accountService;
        this.txRepository = txRepository;
        this.entryRepository = entryRepository;
        this.postingEventRepository = postingEventRepository;
        this.postingService = postingService;
        this.postingWorker = postingWorker;
        this.trialBalanceService = trialBalanceService;
        this.reconciliationService = reconciliationService;
        this.metricsService = metricsService;
        this.commissionPolicyService = commissionPolicyService;
        this.settlementAccrualService = settlementAccrualService;
        this.settlementBatchService = settlementBatchService;
        this.batchRepository = batchRepository;
        this.batchItemRepository = batchItemRepository;
        this.documentGenerationService = documentGenerationService;
        this.documentGenerationWorker = documentGenerationWorker;
        this.documentRepository = documentRepository;
        this.historicalBackfillService = historicalBackfillService;
    }

    @GetMapping("/ledger/accounts")
    @Transactional(readOnly = true)
    public ResponseEntity<List<FinancialDtos.LedgerAccountDto>> listAccounts(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) String currency,
            @AuthenticationPrincipal UserPrincipal principal) {
        UUID effectiveTenant = resolveScopedTenantFilter(principal.getId(), tenantId);
        return ResponseEntity.ok(accountService.listAccounts(effectiveTenant, currency).stream()
                .map(FinancialDtos::toAccountDto)
                .toList());
    }

    @GetMapping("/ledger/transactions")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.LedgerTransactionDto>> listTransactions(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) LedgerTransactionType transactionType,
            @RequestParam(required = false) String sourceEventType,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        UUID effectiveTenant = resolveScopedTenantFilter(principal.getId(), tenantId);
        AccountingBook book = accountService.getDefaultPlatformBook();
        String normCurrency = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : null;
        String cleanSource = (sourceEventType != null && !sourceEventType.isBlank()) ? sourceEventType.trim() : null;
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));

        Page<LedgerTransaction> txPage = txRepository.searchPostedTransactions(
                book.getId(), effectiveTenant, normCurrency, transactionType, cleanSource, from, to, pageable);

        List<UUID> txIds = txPage.getContent().stream().map(LedgerTransaction::getId).toList();
        Map<UUID, List<LedgerEntry>> entriesByTx = txIds.isEmpty()
                ? Map.of()
                : entryRepository.findAllByTransactionIdsWithAccount(txIds).stream()
                        .collect(Collectors.groupingBy(e -> e.getLedgerTransaction().getId()));

        return ResponseEntity.ok(txPage.map(tx ->
                FinancialDtos.toTxDto(tx, entriesByTx.getOrDefault(tx.getId(), List.of()))));
    }

    @GetMapping("/ledger/transactions/{txId}")
    @Transactional(readOnly = true)
    public ResponseEntity<FinancialDtos.LedgerTransactionDto> getTransactionDetail(
            @PathVariable UUID txId,
            @AuthenticationPrincipal UserPrincipal principal) {
        LedgerTransaction tx = txRepository.findById(txId)
                .orElseThrow(() -> new ResourceNotFoundException("Ledger transaction not found: " + txId));
        UUID txTenantId = tx.getTenant() != null ? tx.getTenant().getId() : null;
        tenantAccessService.resolveReconciliationScope(principal.getId(), txTenantId);
        List<LedgerEntry> entries = entryRepository.findAllByTransactionIdWithAccount(txId);
        return ResponseEntity.ok(FinancialDtos.toTxDto(tx, entries));
    }

    @GetMapping("/ledger/trial-balance")
    public ResponseEntity<TrialBalanceService.TrialBalanceReport> getTrialBalance(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(defaultValue = "INR") String currency,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @AuthenticationPrincipal UserPrincipal principal) {
        UUID effectiveTenant = resolveScopedTenantFilter(principal.getId(), tenantId);
        return ResponseEntity.ok(trialBalanceService.generateTrialBalance(effectiveTenant, currency, from, to));
    }

    @GetMapping("/posting-events")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.FinancialPostingEventDto>> listPostingEvents(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) FinancialPostingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        UUID effectiveTenant = resolveScopedTenantFilter(principal.getId(), tenantId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(postingEventRepository.searchEvents(effectiveTenant, status, pageable)
                .map(FinancialDtos::toPostingEventDto));
    }

    @PostMapping("/posting-events/run")
    public ResponseEntity<Map<String, Object>> runPostingWorker(
            @RequestParam(required = false) UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), tenantId);
        int processed = postingWorker.processBatch();
        return ResponseEntity.ok(Map.of("processedCount", processed, "executedAt", Instant.now()));
    }

    @PostMapping("/posting-events/{eventId}/retry")
    public ResponseEntity<FinancialDtos.FinancialPostingEventDto> retryPostingEvent(
            @PathVariable UUID eventId,
            @AuthenticationPrincipal UserPrincipal principal) {
        var ev = postingEventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Posting event not found: " + eventId));
        tenantAccessService.resolveReconciliationScope(principal.getId(), ev.getTenant() != null ? ev.getTenant().getId() : null);
        return ResponseEntity.ok(FinancialDtos.toPostingEventDto(postingService.retryFailedEvent(eventId)));
    }

    @GetMapping("/accounting-reconciliation")
    public ResponseEntity<AccountingReconciliationService.AccountingIntegrityReport> getAccountingReconciliation(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(defaultValue = "INR") String currency,
            @AuthenticationPrincipal UserPrincipal principal) {
        UUID effectiveTenant = resolveScopedTenantFilter(principal.getId(), tenantId);
        return ResponseEntity.ok(reconciliationService.generateIntegrityReport(effectiveTenant, currency));
    }

    @GetMapping("/metrics")
    public ResponseEntity<Map<String, Object>> getMetrics(
            @RequestParam(required = false) UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), tenantId);
        return ResponseEntity.ok(metricsService.snapshot());
    }

    public record CreateCommissionPolicyRequest(
            UUID tenantId,
            String policyCode,
            @Min(0) @Max(10000) int rateBasisPoints,
            ApplicablePaymentSources applicablePaymentSources,
            CommissionRecognitionEvent recognitionEvent,
            RefundReversalPolicy refundReversalPolicy,
            Instant effectiveFrom,
            Instant effectiveUntil,
            boolean testFixture
    ) {}

    @PostMapping("/commission-policies")
    public ResponseEntity<FinancialDtos.CommissionPolicyDto> createCommissionPolicy(
            @Valid @RequestBody CreateCommissionPolicyRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = requireStrictFinanceAuthority(principal.getId(), req.tenantId());
        var policy = commissionPolicyService.createPolicy(
                req.tenantId(),
                req.policyCode(),
                req.rateBasisPoints(),
                req.applicablePaymentSources(),
                req.recognitionEvent(),
                req.refundReversalPolicy(),
                req.effectiveFrom(),
                req.effectiveUntil(),
                req.testFixture(),
                actor
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(FinancialDtos.toPolicyDto(policy));
    }

    @PostMapping("/settlement-accruals/{accrualId}/mark-eligible")
    public ResponseEntity<FinancialDtos.SettlementAccrualDto> markAccrualEligible(
            @PathVariable UUID accrualId,
            @RequestParam(required = false) String reason,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = requirePlatformFinanceAdmin(principal.getId());
        return ResponseEntity.ok(FinancialDtos.toAccrualDto(
                settlementAccrualService.markEligible(accrualId, reason, actor)));
    }

    public record PrepareSettlementBatchRequest(
            @NotNull UUID tenantId,
            String currency,
            Instant periodStart,
            Instant periodEnd,
            List<UUID> accrualIds,
            String notes
    ) {}

    @PostMapping("/settlement-batches")
    @Transactional
    public ResponseEntity<FinancialDtos.SettlementBatchDto> prepareBatch(
            @Valid @RequestBody PrepareSettlementBatchRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = requireStrictFinanceAuthority(principal.getId(), req.tenantId());
        SettlementBatch batch = settlementBatchService.prepareBatch(
                req.tenantId(),
                req.currency(),
                req.periodStart(),
                req.periodEnd(),
                req.accrualIds(),
                req.notes(),
                actor
        );
        List<SettlementBatchItem> items = batchItemRepository.findActiveByBatchIdWithAccrual(batch.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(FinancialDtos.toBatchDto(batch, items));
    }

    @PostMapping("/settlement-batches/{batchId}/review")
    @Transactional
    public ResponseEntity<FinancialDtos.SettlementBatchDto> submitForReview(
            @PathVariable UUID batchId,
            @AuthenticationPrincipal UserPrincipal principal) {
        SettlementBatch existing = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        User actor = requireStrictFinanceAuthority(principal.getId(), existing.getTenant().getId());
        SettlementBatch updated = settlementBatchService.submitForReview(batchId, actor);
        return ResponseEntity.ok(FinancialDtos.toBatchDto(updated, batchItemRepository.findActiveByBatchIdWithAccrual(batchId)));
    }

    public record ApproveSettlementBatchRequest(String reviewNotes) {}

    @PostMapping("/settlement-batches/{batchId}/approve")
    @Transactional
    public ResponseEntity<FinancialDtos.SettlementBatchDto> approveBatch(
            @PathVariable UUID batchId,
            @RequestBody(required = false) ApproveSettlementBatchRequest req,
            @AuthenticationPrincipal UserPrincipal principal) {
        SettlementBatch existing = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        User actor = requireStrictFinanceAuthority(principal.getId(), existing.getTenant().getId());
        SettlementBatch approved = settlementBatchService.approveBatch(
                batchId, req != null ? req.reviewNotes() : null, actor);
        return ResponseEntity.ok(FinancialDtos.toBatchDto(approved, batchItemRepository.findActiveByBatchIdWithAccrual(batchId)));
    }

    @PostMapping("/settlement-batches/{batchId}/cancel")
    @Transactional
    public ResponseEntity<FinancialDtos.SettlementBatchDto> cancelBatch(
            @PathVariable UUID batchId,
            @RequestParam(required = false) String reason,
            @AuthenticationPrincipal UserPrincipal principal) {
        SettlementBatch existing = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        User actor = requireStrictFinanceAuthority(principal.getId(), existing.getTenant().getId());
        SettlementBatch cancelled = settlementBatchService.cancelBatch(batchId, reason, actor);
        return ResponseEntity.ok(FinancialDtos.toBatchDto(cancelled, List.of()));
    }

    @PostMapping("/backfill")
    public ResponseEntity<HistoricalBackfillService.BackfillReport> runHistoricalBackfill(
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(required = false) UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        User actor = requirePlatformFinanceAdmin(principal.getId());
        return ResponseEntity.ok(historicalBackfillService.runBackfill(dryRun, tenantId, actor));
    }

    @PostMapping("/documents/jobs/run")
    public ResponseEntity<Map<String, Object>> runDocumentJobs(
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), null);
        int processed = documentGenerationWorker.processBatch();
        return ResponseEntity.ok(Map.of("processedCount", processed, "executedAt", Instant.now()));
    }

    @PostMapping("/documents/{documentId}/retry")
    public ResponseEntity<FinancialDtos.FinancialDocumentDto> retryDocument(
            @PathVariable UUID documentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.resolveReconciliationScope(principal.getId(), null);
        FinancialDocument queued = documentGenerationService.retryDocumentGeneration(documentId);
        entityManager.clear();
        FinancialDocument latest = documentRepository.findById(queued.getId()).orElse(queued);
        return ResponseEntity.ok(FinancialDtos.toDocumentDto(latest));
    }

    private UUID resolveScopedTenantFilter(UUID userId, UUID requestedTenantId) {
        TenantAccessService.ReconciliationAccessScope scope =
                tenantAccessService.resolveReconciliationScope(userId, requestedTenantId);
        if (requestedTenantId != null) {
            return requestedTenantId;
        }
        return scope.unrestrictedGlobal() ? null : scope.allowedTenantIds().iterator().next();
    }

    /**
     * Enforces strict FINANCE_MANAGER or PLATFORM_ADMIN authority (VENUE_OWNER cannot self-prepare/approve payouts).
     */
    private User requireStrictFinanceAuthority(UUID userId, UUID tenantId) {
        TenantAccessService.ReconciliationAccessScope scope =
                tenantAccessService.resolveReconciliationScope(userId, tenantId);
        if (scope.platformAdmin()) {
            return scope.user();
        }
        if (tenantId != null) {
            var access = tenantAccessService.requireDiscretionaryOrCorrectionAccess(userId, tenantId);
            if (access.effectiveRole() == RoleType.FINANCE_MANAGER) {
                return access.user();
            }
        }
        throw new AccessDeniedException(
                "Access denied: Commission policy and settlement batch operations strictly require FINANCE_MANAGER or PLATFORM_ADMIN.");
    }

    private User requirePlatformFinanceAdmin(UUID userId) {
        TenantAccessService.ReconciliationAccessScope scope =
                tenantAccessService.resolveReconciliationScope(userId, null);
        if (!scope.platformAdmin() && !scope.user().getGlobalRoles().contains(RoleType.FINANCE_MANAGER)) {
            throw new AccessDeniedException("Access denied: Requires PLATFORM_ADMIN or global FINANCE_MANAGER role.");
        }
        return scope.user();
    }
}
