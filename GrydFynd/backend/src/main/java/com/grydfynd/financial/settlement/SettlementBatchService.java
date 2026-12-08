package com.grydfynd.financial.settlement;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.settlement.entity.SettlementAccrual;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.financial.settlement.entity.SettlementBatchItem;
import com.grydfynd.financial.settlement.enums.SettlementBatchStatus;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import com.grydfynd.financial.settlement.repository.SettlementAccrualRepository;
import com.grydfynd.financial.settlement.repository.SettlementBatchItemRepository;
import com.grydfynd.financial.settlement.repository.SettlementBatchRepository;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Prepares, reviews, approves, and cancels owner settlement batches.
 * Payout execution / bank transfers remain disabled unless separately authorized.
 */
@Service
public class SettlementBatchService {

    private final SettlementBatchRepository batchRepository;
    private final SettlementBatchItemRepository batchItemRepository;
    private final SettlementAccrualRepository accrualRepository;
    private final TenantRepository tenantRepository;
    private final FinancialProperties financialProperties;
    private final FinancialAuditService auditService;

    public SettlementBatchService(
            SettlementBatchRepository batchRepository,
            SettlementBatchItemRepository batchItemRepository,
            SettlementAccrualRepository accrualRepository,
            TenantRepository tenantRepository,
            FinancialProperties financialProperties,
            FinancialAuditService auditService) {
        this.batchRepository = batchRepository;
        this.batchItemRepository = batchItemRepository;
        this.accrualRepository = accrualRepository;
        this.tenantRepository = tenantRepository;
        this.financialProperties = financialProperties;
        this.auditService = auditService;
    }

    @Transactional
    public SettlementBatch prepareBatch(
            UUID tenantId,
            String currency,
            Instant periodStart,
            Instant periodEnd,
            List<UUID> accrualIds,
            String notes,
            User actor) {

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));
        String normCurrency = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";
        Instant pStart = periodStart != null ? periodStart : Instant.now().minusSeconds(30L * 86400L);
        Instant pEnd = periodEnd != null ? periodEnd : Instant.now().plusSeconds(60L);

        List<SettlementAccrual> lockedAccruals = (accrualIds != null && !accrualIds.isEmpty())
                ? accrualRepository.findAllByIdInForUpdate(accrualIds)
                : accrualRepository.findEligibleForBatchForUpdate(tenantId, normCurrency, pStart, pEnd);

        if (lockedAccruals.isEmpty()) {
            throw new IllegalStateException("No eligible settlement accruals available for batch preparation.");
        }

        long gross = 0L;
        long deductions = 0L;
        long net = 0L;

        for (SettlementAccrual sa : lockedAccruals) {
            if (!sa.getTenant().getId().equals(tenantId)) {
                throw new IllegalArgumentException("Accrual " + sa.getId() + " belongs to a different tenant.");
            }
            if (!normCurrency.equalsIgnoreCase(sa.getCurrency())) {
                throw new IllegalArgumentException("Accrual " + sa.getId() + " currency mismatch.");
            }
            if (sa.getEligibilityStatus() != SettlementEligibilityStatus.ELIGIBLE) {
                throw new IllegalStateException(
                        "Accrual " + sa.getId() + " is not eligible for batching (status=" + sa.getEligibilityStatus() + ").");
            }
            if (sa.getNetAccrualPaise() <= 0L) {
                throw new IllegalStateException("Accrual " + sa.getId() + " has non-positive net amount.");
            }
            gross += sa.getGrossAmountPaise();
            deductions += sa.getCommissionDeductedPaise() + sa.getRefundDeductedPaise();
            net += sa.getNetAccrualPaise();
        }

        SettlementBatch batch = new SettlementBatch();
        batch.setBatchNumber(generateBatchNumber());
        batch.setTenant(tenant);
        batch.setCurrency(normCurrency);
        batch.setPeriodStart(pStart);
        batch.setPeriodEnd(pEnd);
        batch.setGrossEligibleAmountPaise(gross);
        batch.setDeductionsPaise(deductions);
        batch.setNetSettlementAmountPaise(net);
        batch.setStatus(SettlementBatchStatus.DRAFT);
        batch.setReviewNotes(notes);
        batch.setCreatedByUser(actor);
        SettlementBatch savedBatch = batchRepository.saveAndFlush(batch);

        for (SettlementAccrual sa : lockedAccruals) {
            SettlementBatchItem item = new SettlementBatchItem();
            item.setSettlementBatch(savedBatch);
            item.setSettlementAccrual(sa);
            item.setTenant(tenant);
            item.setAllocatedNetPaise(sa.getNetAccrualPaise());
            item.setCurrency(normCurrency);
            item.setActive(true);
            batchItemRepository.saveAndFlush(item);

            sa.setEligibilityStatus(SettlementEligibilityStatus.IN_BATCH);
            sa.setUpdatedAt(Instant.now());
            accrualRepository.save(sa);
        }

        auditService.record(
                tenant,
                "SETTLEMENT_BATCH",
                savedBatch.getId(),
                "SETTLEMENT_BATCH_PREPARED",
                actor,
                ActorType.USER,
                net,
                normCurrency,
                Map.of("batchNumber", savedBatch.getBatchNumber(), "itemCount", lockedAccruals.size()),
                null
        );
        return savedBatch;
    }

    @Transactional
    public SettlementBatch submitForReview(UUID batchId, User actor) {
        SettlementBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        if (batch.getStatus() == SettlementBatchStatus.UNDER_REVIEW) {
            return batch;
        }
        if (batch.getStatus() != SettlementBatchStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT settlement batches can move to UNDER_REVIEW.");
        }
        batch.setStatus(SettlementBatchStatus.UNDER_REVIEW);
        batch.setUpdatedAt(Instant.now());
        return batchRepository.save(batch);
    }

    @Transactional
    public SettlementBatch approveBatch(UUID batchId, String reviewNotes, User actor) {
        SettlementBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        if (batch.getStatus() == SettlementBatchStatus.APPROVED) {
            return batch;
        }
        if (batch.getStatus() != SettlementBatchStatus.DRAFT && batch.getStatus() != SettlementBatchStatus.UNDER_REVIEW) {
            throw new IllegalStateException("Cannot approve settlement batch in status " + batch.getStatus());
        }

        batch.setStatus(SettlementBatchStatus.APPROVED);
        if (reviewNotes != null && !reviewNotes.isBlank()) {
            batch.setReviewNotes(reviewNotes.trim());
        }
        batch.setApprovedByUser(actor);
        batch.setApprovedAt(Instant.now());
        batch.setUpdatedAt(Instant.now());
        SettlementBatch saved = batchRepository.save(batch);

        List<SettlementBatchItem> items = batchItemRepository.findActiveByBatchIdWithAccrual(batchId);
        for (SettlementBatchItem item : items) {
            SettlementAccrual sa = item.getSettlementAccrual();
            sa.setEligibilityStatus(SettlementEligibilityStatus.APPROVED_BATCH);
            sa.setUpdatedAt(Instant.now());
            accrualRepository.save(sa);
        }

        // Payout execution remains disabled: ledger OWNER_PAYABLE is NOT debited as paid out
        auditService.record(
                batch.getTenant(),
                "SETTLEMENT_BATCH",
                saved.getId(),
                "SETTLEMENT_BATCH_APPROVED",
                actor,
                ActorType.USER,
                saved.getNetSettlementAmountPaise(),
                saved.getCurrency(),
                Map.of(
                        "batchNumber", saved.getBatchNumber(),
                        "payoutExecutionEnabled", financialProperties.isPayoutExecutionEnabled()
                ),
                null
        );
        return saved;
    }

    @Transactional
    public SettlementBatch cancelBatch(UUID batchId, String reason, User actor) {
        SettlementBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement batch not found: " + batchId));
        if (batch.getStatus() == SettlementBatchStatus.CANCELLED) {
            return batch;
        }
        if (batch.getStatus() == SettlementBatchStatus.APPROVED) {
            throw new IllegalStateException("Approved settlement batches cannot be cancelled.");
        }

        batch.setStatus(SettlementBatchStatus.CANCELLED);
        batch.setReviewNotes(reason != null ? reason.trim() : "Cancelled");
        batch.setCancelledByUser(actor);
        batch.setCancelledAt(Instant.now());
        batch.setUpdatedAt(Instant.now());
        SettlementBatch saved = batchRepository.save(batch);

        List<SettlementBatchItem> items = batchItemRepository.findActiveByBatchIdWithAccrual(batchId);
        for (SettlementBatchItem item : items) {
            item.setActive(false);
            batchItemRepository.save(item);

            SettlementAccrual sa = item.getSettlementAccrual();
            sa.setEligibilityStatus(sa.getNetAccrualPaise() > 0L
                    ? SettlementEligibilityStatus.ELIGIBLE
                    : SettlementEligibilityStatus.NOT_SETTLEABLE);
            sa.setUpdatedAt(Instant.now());
            accrualRepository.save(sa);
        }

        auditService.record(
                batch.getTenant(),
                "SETTLEMENT_BATCH",
                saved.getId(),
                "SETTLEMENT_BATCH_CANCELLED",
                actor,
                ActorType.USER,
                saved.getNetSettlementAmountPaise(),
                saved.getCurrency(),
                Map.of("batchNumber", saved.getBatchNumber(), "reason", reason != null ? reason : ""),
                null
        );
        return saved;
    }

    private static String generateBatchNumber() {
        long ms = System.currentTimeMillis() % 1_000_000L;
        int rnd = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "STLM-" + ms + "-" + rnd;
    }
}
