package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    @Query("""
        SELECT le FROM LedgerEntry le
        JOIN FETCH le.ledgerAccount la
        WHERE le.ledgerTransaction.id = :txId
        ORDER BY le.entryDirection ASC, la.accountCode ASC
        """)
    List<LedgerEntry> findAllByTransactionIdWithAccount(@Param("txId") UUID txId);

    @Query("""
        SELECT le FROM LedgerEntry le
        JOIN FETCH le.ledgerAccount la
        WHERE le.ledgerTransaction.id IN :txIds
        ORDER BY le.createdAt ASC
        """)
    List<LedgerEntry> findAllByTransactionIdsWithAccount(@Param("txIds") List<UUID> txIds);

    public interface AccountBalanceAggregate {
        UUID getAccountId();
        String getAccountCode();
        String getAccountName();
        String getAccountType();
        String getNormalBalance();
        UUID getTenantId();
        String getCurrency();
        Long getOpeningDebitPaise();
        Long getOpeningCreditPaise();
        Long getPeriodDebitPaise();
        Long getPeriodCreditPaise();
    }

    @Query(value = """
        SELECT
            la.id AS accountId,
            la.account_code AS accountCode,
            la.account_name AS accountName,
            la.account_type AS accountType,
            la.normal_balance AS normalBalance,
            la.tenant_id AS tenantId,
            la.currency AS currency,
            COALESCE(SUM(CASE WHEN lt.id IS NOT NULL AND (CAST(:fromTs AS timestamptz) IS NOT NULL AND lt.effective_at < CAST(:fromTs AS timestamptz)) AND le.entry_direction = 'DEBIT'  THEN le.amount_paise ELSE 0 END), 0) AS openingDebitPaise,
            COALESCE(SUM(CASE WHEN lt.id IS NOT NULL AND (CAST(:fromTs AS timestamptz) IS NOT NULL AND lt.effective_at < CAST(:fromTs AS timestamptz)) AND le.entry_direction = 'CREDIT' THEN le.amount_paise ELSE 0 END), 0) AS openingCreditPaise,
            COALESCE(SUM(CASE WHEN lt.id IS NOT NULL AND (CAST(:fromTs AS timestamptz) IS NULL OR lt.effective_at >= CAST(:fromTs AS timestamptz)) AND (CAST(:toTs AS timestamptz) IS NULL OR lt.effective_at <= CAST(:toTs AS timestamptz)) AND le.entry_direction = 'DEBIT'  THEN le.amount_paise ELSE 0 END), 0) AS periodDebitPaise,
            COALESCE(SUM(CASE WHEN lt.id IS NOT NULL AND (CAST(:fromTs AS timestamptz) IS NULL OR lt.effective_at >= CAST(:fromTs AS timestamptz)) AND (CAST(:toTs AS timestamptz) IS NULL OR lt.effective_at <= CAST(:toTs AS timestamptz)) AND le.entry_direction = 'CREDIT' THEN le.amount_paise ELSE 0 END), 0) AS periodCreditPaise
        FROM ledger_accounts la
        LEFT JOIN ledger_entries le ON le.ledger_account_id = la.id
        LEFT JOIN ledger_transactions lt ON lt.id = le.ledger_transaction_id
            AND lt.status = 'POSTED'
            AND (CAST(:tenantId AS uuid) IS NULL OR lt.tenant_id = CAST(:tenantId AS uuid))
        WHERE la.accounting_book_id = :bookId
          AND la.currency = :currency
          AND (CAST(:tenantId AS uuid) IS NULL OR la.tenant_id = CAST(:tenantId AS uuid) OR la.tenant_id IS NULL)
        GROUP BY la.id, la.account_code, la.account_name, la.account_type, la.normal_balance, la.tenant_id, la.currency
        ORDER BY la.tenant_id NULLS FIRST, la.account_type ASC, la.account_code ASC
        """, nativeQuery = true)
    List<AccountBalanceAggregate> computeTrialBalanceAggregates(
            @Param("bookId") UUID bookId,
            @Param("currency") String currency,
            @Param("tenantId") UUID tenantId,
            @Param("fromTs") Instant fromTs,
            @Param("toTs") Instant toTs
    );

    @Query(value = """
        SELECT
            la.account_code AS accountCode,
            COALESCE(SUM(CASE WHEN le.entry_direction = 'DEBIT'  THEN le.amount_paise ELSE 0 END), 0) AS debitPaise,
            COALESCE(SUM(CASE WHEN le.entry_direction = 'CREDIT' THEN le.amount_paise ELSE 0 END), 0) AS creditPaise
        FROM ledger_accounts la
        JOIN ledger_entries le ON le.ledger_account_id = la.id
        JOIN ledger_transactions lt ON lt.id = le.ledger_transaction_id
        WHERE lt.status = 'POSTED'
          AND lt.accounting_book_id = :bookId
          AND la.currency = :currency
          AND (
              (la.tenant_id = :tenantId)
              OR (la.tenant_id IS NULL AND lt.tenant_id = :tenantId)
          )
        GROUP BY la.account_code
        """, nativeQuery = true)
    List<TenantCodeAggregate> aggregateTenantLedgerTotalsByAccountCode(
            @Param("bookId") UUID bookId,
            @Param("tenantId") UUID tenantId,
            @Param("currency") String currency
    );

    public interface TenantCodeAggregate {
        String getAccountCode();
        Long getDebitPaise();
        Long getCreditPaise();
    }
}
