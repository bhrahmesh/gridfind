package com.grydfynd.financial.ledger.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.entity.LedgerAccount;
import com.grydfynd.financial.ledger.entity.LedgerEntry;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.ledger.enums.EntryDirection;
import com.grydfynd.financial.ledger.enums.LedgerTransactionStatus;
import com.grydfynd.financial.ledger.enums.LedgerTransactionType;
import com.grydfynd.financial.ledger.repository.LedgerEntryRepository;
import com.grydfynd.financial.ledger.repository.LedgerTransactionRepository;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Controlled double-entry transaction & entry posting service backed by PostgreSQL
 * deferred balancing and immutability triggers.
 */
@Service
public class LedgerPostingEngine {

    private final LedgerTransactionRepository txRepository;
    private final LedgerEntryRepository entryRepository;
    private final FinancialAuditService auditService;

    public LedgerPostingEngine(
            LedgerTransactionRepository txRepository,
            LedgerEntryRepository entryRepository,
            FinancialAuditService auditService) {
        this.txRepository = txRepository;
        this.entryRepository = entryRepository;
        this.auditService = auditService;
    }

    public record EntryLine(
            LedgerAccount account,
            EntryDirection direction,
            long amountPaise,
            String description
    ) {}

    public record PostCommand(
            AccountingBook accountingBook,
            Tenant tenant,
            LedgerTransactionType transactionType,
            String sourceEventType,
            UUID sourceEventId,
            String postingPurpose,
            int postingRuleVersion,
            BookingDetails booking,
            PaymentRecord paymentRecord,
            Refund refund,
            PaymentCorrection paymentCorrection,
            String currency,
            String description,
            Instant effectiveAt,
            User actorUser,
            ActorType actorType,
            String correlationId,
            List<EntryLine> lines
    ) {}

    @Transactional
    public LedgerTransaction postBalancedTransaction(PostCommand cmd) {
        Objects.requireNonNull(cmd.accountingBook(), "accountingBook is required");
        Objects.requireNonNull(cmd.transactionType(), "transactionType is required");
        Objects.requireNonNull(cmd.sourceEventType(), "sourceEventType is required");
        Objects.requireNonNull(cmd.sourceEventId(), "sourceEventId is required");

        String purpose = (cmd.postingPurpose() != null && !cmd.postingPurpose().isBlank())
                ? cmd.postingPurpose().trim()
                : "PRIMARY";
        String currency = (cmd.currency() != null && !cmd.currency().isBlank())
                ? cmd.currency().trim().toUpperCase()
                : "INR";

        Optional<LedgerTransaction> existing = txRepository
                .findByAccountingBookIdAndSourceEventTypeAndSourceEventIdAndPostingPurpose(
                        cmd.accountingBook().getId(),
                        cmd.sourceEventType(),
                        cmd.sourceEventId(),
                        purpose
                );
        if (existing.isPresent()) {
            return existing.get();
        }

        validateLines(cmd, currency);

        Instant now = Instant.now();
        LedgerTransaction tx = new LedgerTransaction();
        tx.setAccountingBook(cmd.accountingBook());
        tx.setTenant(cmd.tenant());
        tx.setStatus(LedgerTransactionStatus.DRAFT);
        tx.setTransactionType(cmd.transactionType());
        tx.setSourceEventType(cmd.sourceEventType());
        tx.setSourceEventId(cmd.sourceEventId());
        tx.setPostingPurpose(purpose);
        tx.setPostingRuleVersion(cmd.postingRuleVersion() > 0 ? cmd.postingRuleVersion() : 1);
        tx.setBooking(cmd.booking());
        tx.setPaymentRecord(cmd.paymentRecord());
        tx.setRefund(cmd.refund());
        tx.setPaymentCorrection(cmd.paymentCorrection());
        tx.setCurrency(currency);
        tx.setDescription(cmd.description() != null ? cmd.description() : cmd.transactionType().name());
        tx.setEffectiveAt(cmd.effectiveAt() != null ? cmd.effectiveAt() : now);
        tx.setCreatedByUser(cmd.actorUser());
        tx.setCorrelationId(cmd.correlationId());
        LedgerTransaction savedDraft = txRepository.saveAndFlush(tx);

        long totalDebit = 0L;
        for (EntryLine line : cmd.lines()) {
            LedgerEntry entry = new LedgerEntry();
            entry.setLedgerTransaction(savedDraft);
            entry.setLedgerAccount(line.account());
            entry.setEntryDirection(line.direction());
            entry.setAmountPaise(line.amountPaise());
            entry.setCurrency(currency);
            entry.setDescription(line.description());
            entryRepository.saveAndFlush(entry);
            if (line.direction() == EntryDirection.DEBIT) {
                totalDebit = Math.addExact(totalDebit, line.amountPaise());
            }
        }

        savedDraft.setStatus(LedgerTransactionStatus.POSTED);
        savedDraft.setPostedAt(now);
        LedgerTransaction posted = txRepository.saveAndFlush(savedDraft);

        auditService.record(
                cmd.tenant(),
                "LEDGER_TRANSACTION",
                posted.getId(),
                "LEDGER_TRANSACTION_POSTED",
                cmd.actorUser(),
                cmd.actorType(),
                totalDebit,
                currency,
                Map.of(
                        "transactionType", cmd.transactionType().name(),
                        "sourceEventType", cmd.sourceEventType(),
                        "sourceEventId", cmd.sourceEventId().toString(),
                        "postingPurpose", purpose
                ),
                cmd.correlationId()
        );
        return posted;
    }

    @Transactional
    public LedgerTransaction reverseTransaction(
            UUID originalTxId,
            String sourceEventType,
            UUID sourceEventId,
            String postingPurpose,
            String reason,
            User actorUser,
            ActorType actorType,
            String correlationId) {

        LedgerTransaction original = txRepository.findById(originalTxId)
                .orElseThrow(() -> new ResourceNotFoundException("Ledger transaction not found: " + originalTxId));
        if (original.getStatus() != LedgerTransactionStatus.POSTED) {
            throw new IllegalStateException("Only POSTED ledger transactions can be reversed.");
        }

        Optional<LedgerTransaction> existingReversal = txRepository.findByReversalOfTransactionId(originalTxId);
        if (existingReversal.isPresent()) {
            return existingReversal.get();
        }

        List<LedgerEntry> origEntries = entryRepository.findAllByTransactionIdWithAccount(originalTxId);
        if (origEntries.size() < 2) {
            throw new IllegalStateException("Original transaction does not contain valid reversible entries.");
        }

        String purpose = (postingPurpose != null && !postingPurpose.isBlank()) ? postingPurpose.trim() : "REVERSAL";
        Optional<LedgerTransaction> existingBySource = txRepository
                .findByAccountingBookIdAndSourceEventTypeAndSourceEventIdAndPostingPurpose(
                        original.getAccountingBook().getId(),
                        sourceEventType,
                        sourceEventId,
                        purpose
                );
        if (existingBySource.isPresent()) {
            return existingBySource.get();
        }

        Instant now = Instant.now();
        LedgerTransaction reversal = new LedgerTransaction();
        reversal.setAccountingBook(original.getAccountingBook());
        reversal.setTenant(original.getTenant());
        reversal.setStatus(LedgerTransactionStatus.DRAFT);
        reversal.setTransactionType(LedgerTransactionType.TRANSACTION_REVERSAL);
        reversal.setSourceEventType(sourceEventType);
        reversal.setSourceEventId(sourceEventId);
        reversal.setPostingPurpose(purpose);
        reversal.setPostingRuleVersion(original.getPostingRuleVersion());
        reversal.setBooking(original.getBooking());
        reversal.setPaymentRecord(original.getPaymentRecord());
        reversal.setRefund(original.getRefund());
        reversal.setPaymentCorrection(original.getPaymentCorrection());
        reversal.setCurrency(original.getCurrency());
        reversal.setDescription(reason != null && !reason.isBlank()
                ? "Reversal of " + original.getId() + ": " + reason.trim()
                : "Reversal of ledger transaction " + original.getId());
        reversal.setReversalOfTransaction(original);
        reversal.setEffectiveAt(now);
        reversal.setCreatedByUser(actorUser);
        reversal.setCorrelationId(correlationId);
        LedgerTransaction draft = txRepository.saveAndFlush(reversal);

        long totalDebit = 0L;
        for (LedgerEntry oe : origEntries) {
            EntryDirection flipped = (oe.getEntryDirection() == EntryDirection.DEBIT)
                    ? EntryDirection.CREDIT
                    : EntryDirection.DEBIT;
            LedgerEntry revEntry = new LedgerEntry();
            revEntry.setLedgerTransaction(draft);
            revEntry.setLedgerAccount(oe.getLedgerAccount());
            revEntry.setEntryDirection(flipped);
            revEntry.setAmountPaise(oe.getAmountPaise());
            revEntry.setCurrency(oe.getCurrency());
            revEntry.setDescription("Reversal: " + (oe.getDescription() != null ? oe.getDescription() : ""));
            entryRepository.saveAndFlush(revEntry);
            if (flipped == EntryDirection.DEBIT) {
                totalDebit = Math.addExact(totalDebit, oe.getAmountPaise());
            }
        }

        draft.setStatus(LedgerTransactionStatus.POSTED);
        draft.setPostedAt(now);
        LedgerTransaction postedReversal = txRepository.saveAndFlush(draft);

        auditService.record(
                original.getTenant(),
                "LEDGER_TRANSACTION",
                postedReversal.getId(),
                "LEDGER_TRANSACTION_REVERSED",
                actorUser,
                actorType,
                totalDebit,
                original.getCurrency(),
                Map.of("reversalOfTransactionId", originalTxId.toString(), "reason", reason != null ? reason : ""),
                correlationId
        );
        return postedReversal;
    }

    private void validateLines(PostCommand cmd, String currency) {
        List<EntryLine> lines = cmd.lines();
        if (lines == null || lines.size() < 2) {
            throw new IllegalArgumentException("At least two ledger entries (debit and credit) are required.");
        }
        long debitSum = 0L;
        long creditSum = 0L;
        for (EntryLine line : lines) {
            if (line.account() == null || line.direction() == null) {
                throw new IllegalArgumentException("Ledger entry account and direction are required.");
            }
            if (line.amountPaise() <= 0) {
                throw new IllegalArgumentException("Ledger entry amount must be strictly positive.");
            }
            if (!line.account().isActive()) {
                throw new IllegalArgumentException("Cannot post to inactive account: " + line.account().getAccountCode());
            }
            if (!currency.equalsIgnoreCase(line.account().getCurrency())) {
                throw new IllegalArgumentException("Account currency mismatch: expected " + currency + ", got " + line.account().getCurrency());
            }
            if (!line.account().getAccountingBook().getId().equals(cmd.accountingBook().getId())) {
                throw new IllegalArgumentException("Account book mismatch for " + line.account().getAccountCode());
            }
            if (line.account().getTenant() != null
                    && (cmd.tenant() == null || !line.account().getTenant().getId().equals(cmd.tenant().getId()))) {
                throw new IllegalArgumentException("Account tenant mismatch for " + line.account().getAccountCode());
            }
            if (line.direction() == EntryDirection.DEBIT) {
                debitSum = Math.addExact(debitSum, line.amountPaise());
            } else {
                creditSum = Math.addExact(creditSum, line.amountPaise());
            }
        }
        if (debitSum <= 0 || debitSum != creditSum) {
            throw new IllegalArgumentException("Unbalanced ledger transaction: debit=" + debitSum + ", credit=" + creditSum);
        }
    }
}
