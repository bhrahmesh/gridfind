package com.grydfynd.financial.ledger.service;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.ledger.entity.AccountingBook;
import com.grydfynd.financial.ledger.entity.LedgerAccount;
import com.grydfynd.financial.ledger.enums.LedgerAccountCode;
import com.grydfynd.financial.ledger.repository.AccountingBookRepository;
import com.grydfynd.financial.ledger.repository.LedgerAccountRepository;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Resolves controlled Chart of Accounts entries strictly within explicit accounting books
 * and tenant boundaries. Never creates arbitrary unapproved accounts from untrusted requests.
 */
@Service
public class LedgerAccountService {

    public static final String DEFAULT_PLATFORM_BOOK_CODE = "PLATFORM_INR";

    private final AccountingBookRepository bookRepository;
    private final LedgerAccountRepository accountRepository;

    public LedgerAccountService(
            AccountingBookRepository bookRepository,
            LedgerAccountRepository accountRepository) {
        this.bookRepository = bookRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AccountingBook getDefaultPlatformBook() {
        return bookRepository.findByBookCode(DEFAULT_PLATFORM_BOOK_CODE)
                .orElseThrow(() -> new ResourceNotFoundException("Default platform accounting book missing: " + DEFAULT_PLATFORM_BOOK_CODE));
    }

    @Transactional
    public LedgerAccount resolvePlatformAccount(AccountingBook book, LedgerAccountCode code, String currency) {
        if (code.isTenantScoped()) {
            throw new IllegalArgumentException("Account code " + code + " requires a tenant scope.");
        }
        String normCurrency = normalizeCurrency(currency);
        return accountRepository.findPlatformAccount(book.getId(), code.name(), normCurrency)
                .orElseGet(() -> {
                    accountRepository.insertAccountIfAbsent(
                            book.getId(),
                            null,
                            code.name(),
                            code.getDefaultName(),
                            code.getAccountType().name(),
                            code.getNormalBalance().name(),
                            normCurrency
                    );
                    return accountRepository.findPlatformAccount(book.getId(), code.name(), normCurrency)
                            .orElseThrow(() -> new IllegalStateException("Failed to resolve platform account: " + code));
                });
    }

    @Transactional
    public LedgerAccount resolveTenantAccount(AccountingBook book, Tenant tenant, LedgerAccountCode code, String currency) {
        if (!code.isTenantScoped()) {
            return resolvePlatformAccount(book, code, currency);
        }
        if (tenant == null) {
            throw new IllegalArgumentException("Tenant is required for tenant-scoped account " + code);
        }
        String normCurrency = normalizeCurrency(currency);
        return accountRepository.findTenantAccount(book.getId(), tenant.getId(), code.name(), normCurrency)
                .orElseGet(() -> {
                    String scopedName = code.getDefaultName() + " — " + tenant.getBusinessName();
                    if (scopedName.length() > 150) {
                        scopedName = scopedName.substring(0, 150);
                    }
                    accountRepository.insertAccountIfAbsent(
                            book.getId(),
                            tenant.getId(),
                            code.name(),
                            scopedName,
                            code.getAccountType().name(),
                            code.getNormalBalance().name(),
                            normCurrency
                    );
                    return accountRepository.findTenantAccount(book.getId(), tenant.getId(), code.name(), normCurrency)
                            .orElseThrow(() -> new IllegalStateException(
                                    "Failed to resolve tenant account " + code + " for tenant " + tenant.getId()));
                });
    }

    @Transactional(readOnly = true)
    public List<LedgerAccount> listAccounts(UUID tenantId, String currency) {
        AccountingBook book = getDefaultPlatformBook();
        String normCurr = (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : null;
        return accountRepository.findAccountsForScope(book.getId(), tenantId, normCurr);
    }

    private static String normalizeCurrency(String currency) {
        return (currency != null && !currency.isBlank()) ? currency.trim().toUpperCase() : "INR";
    }
}
