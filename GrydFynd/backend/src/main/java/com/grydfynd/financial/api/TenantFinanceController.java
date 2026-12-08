package com.grydfynd.financial.api;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.commission.CommissionPolicyService;
import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.commission.repository.CommissionSnapshotRepository;
import com.grydfynd.financial.documents.DocumentGenerationService;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import com.grydfynd.financial.documents.repository.FinancialDocumentRepository;
import com.grydfynd.financial.settlement.OwnerFinancialBalanceService;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.financial.settlement.entity.SettlementBatchItem;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import com.grydfynd.financial.settlement.repository.SettlementAccrualRepository;
import com.grydfynd.financial.settlement.repository.SettlementBatchItemRepository;
import com.grydfynd.financial.settlement.repository.SettlementBatchRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/finance")
public class TenantFinanceController {

    private final TenantAccessService tenantAccessService;
    private final OwnerFinancialBalanceService balanceService;
    private final CommissionPolicyService commissionPolicyService;
    private final CommissionSnapshotRepository snapshotRepository;
    private final SettlementAccrualRepository accrualRepository;
    private final SettlementBatchRepository batchRepository;
    private final SettlementBatchItemRepository batchItemRepository;
    private final FinancialDocumentRepository documentRepository;
    private final DocumentGenerationService documentGenerationService;

    @PersistenceContext
    private EntityManager entityManager;

    public TenantFinanceController(
            TenantAccessService tenantAccessService,
            OwnerFinancialBalanceService balanceService,
            CommissionPolicyService commissionPolicyService,
            CommissionSnapshotRepository snapshotRepository,
            SettlementAccrualRepository accrualRepository,
            SettlementBatchRepository batchRepository,
            SettlementBatchItemRepository batchItemRepository,
            FinancialDocumentRepository documentRepository,
            DocumentGenerationService documentGenerationService) {
        this.tenantAccessService = tenantAccessService;
        this.balanceService = balanceService;
        this.commissionPolicyService = commissionPolicyService;
        this.snapshotRepository = snapshotRepository;
        this.accrualRepository = accrualRepository;
        this.batchRepository = batchRepository;
        this.batchItemRepository = batchItemRepository;
        this.documentRepository = documentRepository;
        this.documentGenerationService = documentGenerationService;
    }

    @GetMapping("/balances")
    public ResponseEntity<OwnerFinancialBalanceService.OwnerBalanceSummary> getBalances(
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "INR") String currency,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        return ResponseEntity.ok(balanceService.computeTenantBalances(tenantId, currency));
    }

    @GetMapping("/commission-policies")
    public ResponseEntity<List<FinancialDtos.CommissionPolicyDto>> listPolicies(
            @PathVariable UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        List<FinancialDtos.CommissionPolicyDto> dtos = commissionPolicyService.listPolicies(tenantId)
                .stream()
                .map(FinancialDtos::toPolicyDto)
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/commission-statements")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.CommissionSnapshotDto>> listCommissionStatements(
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(snapshotRepository.findAllByTenantIdOrderByCreatedAtDesc(tenantId, pageable)
                .map(FinancialDtos::toSnapshotDto));
    }

    @GetMapping("/settlement-accruals")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.SettlementAccrualDto>> listAccruals(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) SettlementEligibilityStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(accrualRepository.findByTenantAndStatus(tenantId, status, pageable)
                .map(FinancialDtos::toAccrualDto));
    }

    @GetMapping("/settlement-batches")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.SettlementBatchDto>> listBatches(
            @PathVariable UUID tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(batchRepository.searchBatches(tenantId, null, pageable)
                .map(b -> FinancialDtos.toBatchDto(b, List.of())));
    }

    @GetMapping("/settlement-batches/{batchId}")
    @Transactional(readOnly = true)
    public ResponseEntity<FinancialDtos.SettlementBatchDto> getBatchDetail(
            @PathVariable UUID tenantId,
            @PathVariable UUID batchId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        SettlementBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        if (!batch.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Settlement batch does not belong to specified tenant.");
        }
        List<SettlementBatchItem> items = batchItemRepository.findActiveByBatchIdWithAccrual(batchId);
        return ResponseEntity.ok(FinancialDtos.toBatchDto(batch, items));
    }

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<FinancialDtos.FinancialDocumentDto>> listDocuments(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) FinancialDocumentType documentType,
            @RequestParam(required = false) FinancialDocumentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return ResponseEntity.ok(documentRepository.findTenantDocuments(tenantId, documentType, status, pageable)
                .map(FinancialDtos::toDocumentDto));
    }

    @PostMapping("/documents/commission-statement/{snapshotId}")
    public ResponseEntity<FinancialDtos.FinancialDocumentDto> generateCommissionStatement(
            @PathVariable UUID tenantId,
            @PathVariable UUID snapshotId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        CommissionSnapshot cs = snapshotRepository.findById(snapshotId)
                .orElseThrow(() -> new ResourceNotFoundException("Commission snapshot not found: " + snapshotId));
        if (!cs.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Commission snapshot does not belong to specified tenant.");
        }
        FinancialDocument doc = documentGenerationService.enqueueCommissionStatement(cs);
        entityManager.clear();
        FinancialDocument latest = documentRepository.findById(doc.getId()).orElse(doc);
        return ResponseEntity.status(HttpStatus.CREATED).body(FinancialDtos.toDocumentDto(latest));
    }

    @PostMapping("/documents/settlement-statement/{batchId}")
    public ResponseEntity<FinancialDtos.FinancialDocumentDto> generateSettlementStatement(
            @PathVariable UUID tenantId,
            @PathVariable UUID batchId,
            @AuthenticationPrincipal UserPrincipal principal) {
        tenantAccessService.requireDiscretionaryOrCorrectionAccess(principal.getId(), tenantId);
        SettlementBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        if (!batch.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Settlement batch does not belong to specified tenant.");
        }
        FinancialDocument doc = documentGenerationService.enqueueSettlementStatement(batch);
        entityManager.clear();
        FinancialDocument latest = documentRepository.findById(doc.getId()).orElse(doc);
        return ResponseEntity.status(HttpStatus.CREATED).body(FinancialDtos.toDocumentDto(latest));
    }
}
