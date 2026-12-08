package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.LedgerAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, UUID> {

    @Query("""
        SELECT la FROM LedgerAccount la
        WHERE la.accountingBook.id = :bookId
          AND la.tenant IS NULL
          AND la.accountCode = :code
          AND la.currency = :currency
        """)
    Optional<LedgerAccount> findPlatformAccount(
            @Param("bookId") UUID bookId,
            @Param("code") String code,
            @Param("currency") String currency
    );

    @Query("""
        SELECT la FROM LedgerAccount la
        WHERE la.accountingBook.id = :bookId
          AND la.tenant.id = :tenantId
          AND la.accountCode = :code
          AND la.currency = :currency
        """)
    Optional<LedgerAccount> findTenantAccount(
            @Param("bookId") UUID bookId,
            @Param("tenantId") UUID tenantId,
            @Param("code") String code,
            @Param("currency") String currency
    );

    @Modifying
    @Query(value = """
        INSERT INTO ledger_accounts (
            accounting_book_id, tenant_id, account_code, account_name,
            account_type, normal_balance, currency, is_control_account, active
        ) VALUES (
            :bookId, :tenantId, :code, :name,
            :accountType, :normalBalance, :currency, FALSE, TRUE
        )
        ON CONFLICT (
            accounting_book_id,
            COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
            account_code,
            currency
        ) DO NOTHING
        """, nativeQuery = true)
    void insertAccountIfAbsent(
            @Param("bookId") UUID bookId,
            @Param("tenantId") UUID tenantId,
            @Param("code") String code,
            @Param("name") String name,
            @Param("accountType") String accountType,
            @Param("normalBalance") String normalBalance,
            @Param("currency") String currency
    );

    @Query("""
        SELECT la FROM LedgerAccount la
        WHERE la.accountingBook.id = :bookId
          AND (:tenantId IS NULL OR la.tenant IS NULL OR la.tenant.id = :tenantId)
          AND (:currency IS NULL OR la.currency = :currency)
        ORDER BY la.tenant.id NULLS FIRST, la.accountType ASC, la.accountCode ASC
        """)
    List<LedgerAccount> findAccountsForScope(
            @Param("bookId") UUID bookId,
            @Param("tenantId") UUID tenantId,
            @Param("currency") String currency
    );
}
