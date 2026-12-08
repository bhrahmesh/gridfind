package com.grydfynd.financial.settlement.repository;

import com.grydfynd.financial.settlement.entity.SettlementBatchItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SettlementBatchItemRepository extends JpaRepository<SettlementBatchItem, UUID> {

    @Query("""
        SELECT sbi FROM SettlementBatchItem sbi
        JOIN FETCH sbi.settlementAccrual sa
        WHERE sbi.settlementBatch.id = :batchId
          AND sbi.active = TRUE
        ORDER BY sa.createdAt ASC
        """)
    List<SettlementBatchItem> findActiveByBatchIdWithAccrual(@Param("batchId") UUID batchId);
}
