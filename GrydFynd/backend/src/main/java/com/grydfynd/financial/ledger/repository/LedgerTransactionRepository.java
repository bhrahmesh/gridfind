package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.ledger.enums.LedgerTransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    Optional<LedgerTransaction> findByAccountingBookIdAndSourceEventTypeAndSourceEventIdAndPostingPurpose(
            UUID accountingBookId,
            String sourceEventType,
            UUID sourceEventId,
            String postingPurpose
    );

    Optional<LedgerTransaction> findByReversalOfTransactionId(UUID originalTransactionId);

    List<LedgerTransaction> findAllByBookingIdOrderByEffectiveAtAsc(UUID bookingId);

    List<LedgerTransaction> findAllByPaymentRecordIdOrderByEffectiveAtAsc(UUID paymentRecordId);

    List<LedgerTransaction> findAllByRefundIdOrderByEffectiveAtAsc(UUID refundId);

    @Query("""
        SELECT lt FROM LedgerTransaction lt
        WHERE lt.accountingBook.id = :bookId
          AND lt.status = com.grydfynd.financial.ledger.enums.LedgerTransactionStatus.POSTED
          AND (:tenantId IS NULL OR lt.tenant.id = :tenantId)
          AND (:currency IS NULL OR lt.currency = :currency)
          AND (:txType IS NULL OR lt.transactionType = :txType)
          AND (:sourceEventType IS NULL OR lt.sourceEventType = :sourceEventType)
          AND (cast(:fromTs as timestamp) IS NULL OR lt.effectiveAt >= :fromTs)
          AND (cast(:toTs as timestamp) IS NULL OR lt.effectiveAt <= :toTs)
        ORDER BY lt.effectiveAt DESC, lt.createdAt DESC
        """)
    Page<LedgerTransaction> searchPostedTransactions(
            @Param("bookId") UUID bookId,
            @Param("tenantId") UUID tenantId,
            @Param("currency") String currency,
            @Param("txType") LedgerTransactionType txType,
            @Param("sourceEventType") String sourceEventType,
            @Param("fromTs") Instant fromTs,
            @Param("toTs") Instant toTs,
            Pageable pageable
    );
}
