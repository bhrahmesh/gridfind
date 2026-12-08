package com.grydfynd.financial.ledger.service;

import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.repository.LedgerEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class TrialBalanceService {

    private final LedgerAccountService accountService;
    private final LedgerEntryRepository entryRepository;

    public TrialBalanceService(
            LedgerAccountService accountService,
            LedgerEntryRepository entryRepository) {
        this.accountService = accountService;
        this.entryRepository = entryRepository;
    }

    public record TrialBalanceLine(
            UUID accountId,
            String accountCode,
            String accountName,
            String accountType,
            String normalBalance,
            UUID tenantId,
            String currency,
            long openingDebitPaise,
            long openingCreditPaise,
            long openingNetBalancePaise,
            long periodDebitPaise,
            long periodCreditPaise,
            long closingDebitPaise,
            long closingCreditPaise,
            long closingNetBalancePaise
    ) {}

    public record TrialBalanceReport(
            String accountingBookCode,
            String currency,
            UUID tenantId,
            Instant from,
            Instant to,
            long totalOpeningDebitsPaise,
            long totalOpeningCreditsPaise,
            long totalPeriodDebitsPaise,
            long totalPeriodCreditsPaise,
            long totalClosingDebitsPaise,
            long totalClosingCreditsPaise,
            long closingDifferencePaise,
            boolean balanced,
            List<TrialBalanceLine> accounts
    ) {}

    @Transactional(readOnly = true)
    public TrialBalanceReport generateTrialBalance(UUID tenantId, String currency, Instant from, Instant to) {
        AccountingBook book = accountService.getDefaultPlatformBook();
        String normCurrency = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";
        List<LedgerEntryRepository.AccountBalanceAggregate> rows =
                entryRepository.computeTrialBalanceAggregates(book.getId(), normCurrency, tenantId, from, to);

        List<TrialBalanceLine> lines = new ArrayList<>(rows.size());
        long sumOpenDr = 0, sumOpenCr = 0, sumPeriodDr = 0, sumPeriodCr = 0, sumCloseDr = 0, sumCloseCr = 0;

        for (LedgerEntryRepository.AccountBalanceAggregate r : rows) {
            long openDr = r.getOpeningDebitPaise();
            long openCr = r.getOpeningCreditPaise();
            long perDr = r.getPeriodDebitPaise();
            long perCr = r.getPeriodCreditPaise();
            long closeDr = openDr + perDr;
            long closeCr = openCr + perCr;

            boolean creditNormal = "CREDIT".equalsIgnoreCase(r.getNormalBalance());
            long openNet = creditNormal ? (openCr - openDr) : (openDr - openCr);
            long closeNet = creditNormal ? (closeCr - closeDr) : (closeDr - closeCr);

            if (openDr != 0 || openCr != 0 || perDr != 0 || perCr != 0) {
                lines.add(new TrialBalanceLine(
                        r.getAccountId(),
                        r.getAccountCode(),
                        r.getAccountName(),
                        r.getAccountType(),
                        r.getNormalBalance(),
                        r.getTenantId(),
                        r.getCurrency(),
                        openDr, openCr, openNet,
                        perDr, perCr,
                        closeDr, closeCr, closeNet
                ));
            }
            sumOpenDr += openDr;
            sumOpenCr += openCr;
            sumPeriodDr += perDr;
            sumPeriodCr += perCr;
            sumCloseDr += closeDr;
            sumCloseCr += closeCr;
        }

        long diff = sumCloseDr - sumCloseCr;
        return new TrialBalanceReport(
                book.getBookCode(),
                normCurrency,
                tenantId,
                from,
                to,
                sumOpenDr, sumOpenCr,
                sumPeriodDr, sumPeriodCr,
                sumCloseDr, sumCloseCr,
                diff,
                diff == 0L,
                lines
        );
    }
}
