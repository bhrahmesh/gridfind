package com.grydfynd.financial.settlement.repository;

import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.financial.settlement.enums.SettlementBatchStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SettlementBatchRepository extends JpaRepository<SettlementBatch, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sb FROM SettlementBatch sb WHERE sb.id = :id")
    Optional<SettlementBatch> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
        SELECT sb FROM SettlementBatch sb
        WHERE (:tenantId IS NULL OR sb.tenant.id = :tenantId)
          AND (:status IS NULL OR sb.status = :status)
        ORDER BY sb.createdAt DESC
        """)
    Page<SettlementBatch> searchBatches(
            @Param("tenantId") UUID tenantId,
            @Param("status") SettlementBatchStatus status,
            Pageable pageable
    );
}
