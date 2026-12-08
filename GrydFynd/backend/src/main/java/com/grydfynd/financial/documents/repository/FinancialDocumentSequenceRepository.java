package com.grydfynd.financial.documents.repository;

import com.grydfynd.financial.documents.entity.FinancialDocumentSequence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface FinancialDocumentSequenceRepository extends JpaRepository<FinancialDocumentSequence, UUID> {

    @Query(value = """
        INSERT INTO financial_document_sequences (tenant_id, tenant_code, document_type, period_key, last_sequence, updated_at)
        VALUES (:tenantId, :tenantCode, :documentType, :periodKey, 1, now())
        ON CONFLICT (tenant_id, document_type, period_key)
        DO UPDATE SET
            last_sequence = financial_document_sequences.last_sequence + 1,
            updated_at = now()
        RETURNING last_sequence
        """, nativeQuery = true)
    long incrementAndGetSequence(
            @Param("tenantId") UUID tenantId,
            @Param("tenantCode") String tenantCode,
            @Param("documentType") String documentType,
            @Param("periodKey") String periodKey
    );
}
