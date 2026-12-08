package com.grydfynd.financial.api;

import com.grydfynd.financial.commission.entity.CommissionPolicy;
import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.ledger.entity.FinancialPostingEvent;
import com.grydfynd.financial.ledger.entity.LedgerAccount;
import com.grydfynd.financial.ledger.entity.LedgerEntry;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.settlement.entity.SettlementAccrual;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.financial.settlement.entity.SettlementBatchItem;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FinancialDtos {

    private FinancialDtos() {}

    public record LedgerAccountDto(
            UUID id,
            String accountingBookCode,
            UUID tenantId,
            String accountCode,
            String accountName,
            String accountType,
            String normalBalance,
            String currency,
            boolean controlAccount,
            boolean active
    ) {}

    public record LedgerEntryDto(
            UUID id,
            UUID accountId,
            String accountCode,
            String accountName,
            String accountType,
            String direction,
            long amountPaise,
            String currency,
            String description
    ) {}

    public record LedgerTransactionDto(
            UUID id,
            String accountingBookCode,
            UUID tenantId,
            String tenantName,
            String status,
            String transactionType,
            String sourceEventType,
            UUID sourceEventId,
            String postingPurpose,
            int postingRuleVersion,
            UUID bookingId,
            String bookingReference,
            UUID paymentRecordId,
            UUID refundId,
            String currency,
            String description,
            UUID reversalOfTransactionId,
            Instant effectiveAt,
            Instant postedAt,
            List<LedgerEntryDto> entries
    ) {}

    public record FinancialPostingEventDto(
            UUID id,
            String eventType,
            UUID sourceId,
            String postingPurpose,
            UUID tenantId,
            UUID bookingId,
            String status,
            int attemptCount,
            int maxAttempts,
            Instant nextAttemptAt,
            UUID ledgerTransactionId,
            String lastErrorCode,
            String lastErrorMessage,
            Instant postedAt,
            Instant createdAt
    ) {}

    public record CommissionPolicyDto(
            UUID id,
            UUID tenantId,
            String policyCode,
            int policyVersion,
            int rateBasisPoints,
            String calculationBasis,
            String applicablePaymentSources,
            String recognitionEvent,
            String refundReversalPolicy,
            Instant effectiveFrom,
            Instant effectiveUntil,
            boolean testFixture,
            boolean active
    ) {}

    public record CommissionSnapshotDto(
            UUID id,
            UUID bookingId,
            String bookingReference,
            UUID paymentRecordId,
            UUID tenantId,
            int policyVersion,
            int rateBasisPoints,
            String calculationBasis,
            String applicablePaymentSources,
            long eligibleAmountPaise,
            long commissionAmountPaise,
            long recognizedCommissionPaise,
            long reversedCommissionPaise,
            long netCommissionPaise,
            String status,
            String currency,
            String recognitionEvent,
            String refundReversalPolicy,
            Instant createdAt
    ) {}

    public record SettlementAccrualDto(
            UUID id,
            UUID tenantId,
            UUID bookingId,
            String bookingReference,
            UUID paymentRecordId,
            UUID ledgerTransactionId,
            String currency,
            long grossAmountPaise,
            long commissionDeductedPaise,
            long refundDeductedPaise,
            long netAccrualPaise,
            String eligibilityStatus,
            String eligibilityReason,
            Instant eligibleAt,
            Instant createdAt
    ) {}

    public record SettlementBatchItemDto(
            UUID itemId,
            UUID accrualId,
            UUID bookingId,
            String bookingReference,
            UUID paymentRecordId,
            long allocatedNetPaise,
            String currency
    ) {}

    public record SettlementBatchDto(
            UUID id,
            String batchNumber,
            UUID tenantId,
            String tenantName,
            String currency,
            Instant periodStart,
            Instant periodEnd,
            long grossEligibleAmountPaise,
            long deductionsPaise,
            long netSettlementAmountPaise,
            String status,
            String reviewNotes,
            Instant createdAt,
            Instant approvedAt,
            Instant cancelledAt,
            boolean payoutTransferExecuted,
            List<SettlementBatchItemDto> items
    ) {}

    public record FinancialDocumentDto(
            UUID id,
            UUID tenantId,
            String documentType,
            String documentNumber,
            String documentStatus,
            boolean taxDocument,
            String verificationLabel,
            String sourceEventType,
            UUID sourceEventId,
            UUID bookingId,
            String bookingReference,
            UUID paymentRecordId,
            UUID refundId,
            UUID settlementBatchId,
            String currency,
            long totalAmountPaise,
            String contentChecksum,
            Long fileSizeBytes,
            Instant issuedAt,
            Instant generatedAt,
            String documentSnapshot
    ) {}

    public static LedgerAccountDto toAccountDto(LedgerAccount la) {
        return new LedgerAccountDto(
                la.getId(),
                la.getAccountingBook().getBookCode(),
                la.getTenant() != null ? la.getTenant().getId() : null,
                la.getAccountCode(),
                la.getAccountName(),
                la.getAccountType().name(),
                la.getNormalBalance().name(),
                la.getCurrency(),
                la.isControlAccount(),
                la.isActive()
        );
    }

    public static LedgerTransactionDto toTxDto(LedgerTransaction tx, List<LedgerEntry> entries) {
        List<LedgerEntryDto> lineDtos = entries.stream()
                .map(le -> new LedgerEntryDto(
                        le.getId(),
                        le.getLedgerAccount().getId(),
                        le.getLedgerAccount().getAccountCode(),
                        le.getLedgerAccount().getAccountName(),
                        le.getLedgerAccount().getAccountType().name(),
                        le.getEntryDirection().name(),
                        le.getAmountPaise(),
                        le.getCurrency(),
                        le.getDescription()
                ))
                .toList();
        return new LedgerTransactionDto(
                tx.getId(),
                tx.getAccountingBook().getBookCode(),
                tx.getTenant() != null ? tx.getTenant().getId() : null,
                tx.getTenant() != null ? tx.getTenant().getBusinessName() : "Platform",
                tx.getStatus().name(),
                tx.getTransactionType().name(),
                tx.getSourceEventType(),
                tx.getSourceEventId(),
                tx.getPostingPurpose(),
                tx.getPostingRuleVersion(),
                tx.getBooking() != null ? tx.getBooking().getId() : null,
                tx.getBooking() != null ? tx.getBooking().getBookingReference() : null,
                tx.getPaymentRecord() != null ? tx.getPaymentRecord().getId() : null,
                tx.getRefund() != null ? tx.getRefund().getId() : null,
                tx.getCurrency(),
                tx.getDescription(),
                tx.getReversalOfTransaction() != null ? tx.getReversalOfTransaction().getId() : null,
                tx.getEffectiveAt(),
                tx.getPostedAt(),
                lineDtos
        );
    }

    public static FinancialPostingEventDto toPostingEventDto(FinancialPostingEvent ev) {
        return new FinancialPostingEventDto(
                ev.getId(),
                ev.getEventType().name(),
                ev.getSourceId(),
                ev.getPostingPurpose(),
                ev.getTenant() != null ? ev.getTenant().getId() : null,
                ev.getBooking() != null ? ev.getBooking().getId() : null,
                ev.getStatus().name(),
                ev.getAttemptCount(),
                ev.getMaxAttempts(),
                ev.getNextAttemptAt(),
                ev.getLedgerTransactionId(),
                ev.getLastErrorCode(),
                ev.getLastErrorMessage(),
                ev.getPostedAt(),
                ev.getCreatedAt()
        );
    }

    public static CommissionPolicyDto toPolicyDto(CommissionPolicy cp) {
        return new CommissionPolicyDto(
                cp.getId(),
                cp.getTenant() != null ? cp.getTenant().getId() : null,
                cp.getPolicyCode(),
                cp.getPolicyVersion(),
                cp.getRateBasisPoints(),
                cp.getCalculationBasis(),
                cp.getApplicablePaymentSources().name(),
                cp.getRecognitionEvent().name(),
                cp.getRefundReversalPolicy().name(),
                cp.getEffectiveFrom(),
                cp.getEffectiveUntil(),
                cp.isTestFixture(),
                cp.isActive()
        );
    }

    public static CommissionSnapshotDto toSnapshotDto(CommissionSnapshot cs) {
        return new CommissionSnapshotDto(
                cs.getId(),
                cs.getBooking().getId(),
                cs.getBooking().getBookingReference(),
                cs.getPaymentRecord().getId(),
                cs.getTenant().getId(),
                cs.getPolicyVersion(),
                cs.getRateBasisPoints(),
                cs.getCalculationBasis(),
                cs.getApplicablePaymentSources().name(),
                cs.getEligibleAmountPaise(),
                cs.getCommissionAmountPaise(),
                cs.getRecognizedCommissionPaise(),
                cs.getReversedCommissionPaise(),
                cs.getRecognizedCommissionPaise() - cs.getReversedCommissionPaise(),
                cs.getStatus().name(),
                cs.getCurrency(),
                cs.getRecognitionEvent().name(),
                cs.getRefundReversalPolicy().name(),
                cs.getCreatedAt()
        );
    }

    public static SettlementAccrualDto toAccrualDto(SettlementAccrual sa) {
        return new SettlementAccrualDto(
                sa.getId(),
                sa.getTenant().getId(),
                sa.getBooking().getId(),
                sa.getBooking().getBookingReference(),
                sa.getPaymentRecord().getId(),
                sa.getLedgerTransaction() != null ? sa.getLedgerTransaction().getId() : null,
                sa.getCurrency(),
                sa.getGrossAmountPaise(),
                sa.getCommissionDeductedPaise(),
                sa.getRefundDeductedPaise(),
                sa.getNetAccrualPaise(),
                sa.getEligibilityStatus().name(),
                sa.getEligibilityReason(),
                sa.getEligibleAt(),
                sa.getCreatedAt()
        );
    }

    public static SettlementBatchDto toBatchDto(SettlementBatch sb, List<SettlementBatchItem> items) {
        List<SettlementBatchItemDto> itemDtos = items == null ? List.of() : items.stream()
                .map(i -> new SettlementBatchItemDto(
                        i.getId(),
                        i.getSettlementAccrual().getId(),
                        i.getSettlementAccrual().getBooking().getId(),
                        i.getSettlementAccrual().getBooking().getBookingReference(),
                        i.getSettlementAccrual().getPaymentRecord().getId(),
                        i.getAllocatedNetPaise(),
                        i.getCurrency()
                ))
                .toList();
        return new SettlementBatchDto(
                sb.getId(),
                sb.getBatchNumber(),
                sb.getTenant().getId(),
                sb.getTenant().getBusinessName(),
                sb.getCurrency(),
                sb.getPeriodStart(),
                sb.getPeriodEnd(),
                sb.getGrossEligibleAmountPaise(),
                sb.getDeductionsPaise(),
                sb.getNetSettlementAmountPaise(),
                sb.getStatus().name(),
                sb.getReviewNotes(),
                sb.getCreatedAt(),
                sb.getApprovedAt(),
                sb.getCancelledAt(),
                false,
                itemDtos
        );
    }

    public static FinancialDocumentDto toDocumentDto(FinancialDocument doc) {
        return new FinancialDocumentDto(
                doc.getId(),
                doc.getTenant().getId(),
                doc.getDocumentType().name(),
                doc.getDocumentNumber(),
                doc.getDocumentStatus().name(),
                doc.isTaxDocument(),
                doc.getVerificationLabel(),
                doc.getSourceEventType(),
                doc.getSourceEventId(),
                doc.getBooking() != null ? doc.getBooking().getId() : null,
                doc.getBooking() != null ? doc.getBooking().getBookingReference() : null,
                doc.getPaymentRecord() != null ? doc.getPaymentRecord().getId() : null,
                doc.getRefund() != null ? doc.getRefund().getId() : null,
                doc.getSettlementBatch() != null ? doc.getSettlementBatch().getId() : null,
                doc.getCurrency(),
                doc.getTotalAmountPaise(),
                doc.getContentChecksum(),
                doc.getFileSizeBytes(),
                doc.getIssuedAt(),
                doc.getGeneratedAt(),
                doc.getDocumentSnapshot()
        );
    }
}
