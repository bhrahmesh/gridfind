package com.grydfynd.financial.settlement.repository;

import com.grydfynd.financial.settlement.entity.SettlementAccrual;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SettlementAccrualRepository extends JpaRepository<SettlementAccrual, UUID> {

    Optional<SettlementAccrual> findByPaymentRecordId(UUID paymentRecordId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sa FROM SettlementAccrual sa WHERE sa.paymentRecord.id = :paymentRecordId")
    Optional<SettlementAccrual> findByPaymentRecordIdForUpdate(@Param("paymentRecordId") UUID paymentRecordId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT sa FROM SettlementAccrual sa
        WHERE sa.tenant.id = :tenantId
          AND sa.currency = :currency
          AND sa.eligibilityStatus = com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus.ELIGIBLE
          AND sa.netAccrualPaise > 0
          AND sa.createdAt >= :periodStart
          AND sa.createdAt <= :periodEnd
        ORDER BY sa.createdAt ASC, sa.id ASC
        """)
    List<SettlementAccrual> findEligibleForBatchForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("currency") String currency,
            @Param("periodStart") Instant periodStart,
            @Param("periodEnd") Instant periodEnd
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sa FROM SettlementAccrual sa WHERE sa.id IN :ids")
    List<SettlementAccrual> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

    @Query("""
        SELECT sa FROM SettlementAccrual sa
        WHERE sa.tenant.id = :tenantId
          AND (:status IS NULL OR sa.eligibilityStatus = :status)
        ORDER BY sa.createdAt DESC
        """)
    Page<SettlementAccrual> findByTenantAndStatus(
            @Param("tenantId") UUID tenantId,
            @Param("status") SettlementEligibilityStatus status,
            Pageable pageable
    );

    @Query("""
        SELECT COALESCE(SUM(sa.netAccrualPaise), 0)
        FROM SettlementAccrual sa
        WHERE sa.tenant.id = :tenantId
          AND sa.currency = :currency
          AND sa.eligibilityStatus = :status
        """)
    long sumNetByTenantCurrencyAndStatus(
            @Param("tenantId") UUID tenantId,
            @Param("currency") String currency,
            @Param("status") SettlementEligibilityStatus status
    );
}
