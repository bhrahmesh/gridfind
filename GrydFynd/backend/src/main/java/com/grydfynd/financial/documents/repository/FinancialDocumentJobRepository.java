package com.grydfynd.financial.documents.repository;

import com.grydfynd.financial.documents.entity.FinancialDocumentJob;
import com.grydfynd.financial.documents.enums.DocumentJobStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FinancialDocumentJobRepository extends JpaRepository<FinancialDocumentJob, UUID> {

    Optional<FinancialDocumentJob> findByFinancialDocumentId(UUID financialDocumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fdj FROM FinancialDocumentJob fdj WHERE fdj.id = :id")
    Optional<FinancialDocumentJob> findByIdForUpdate(@Param("id") UUID id);

    @Query(value = """
        SELECT id FROM financial_document_jobs
        WHERE (
            status IN ('PENDING', 'FAILED') AND next_attempt_at <= :now
        ) OR (
            status = 'PROCESSING' AND lease_expires_at IS NOT NULL AND lease_expires_at < :now
        )
        ORDER BY next_attempt_at ASC, id ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<UUID> findClaimableIdsForUpdate(@Param("now") Instant now, @Param("batchSize") int batchSize);

    long countByStatusIn(List<DocumentJobStatus> statuses);

    long countByStatus(DocumentJobStatus status);
}
