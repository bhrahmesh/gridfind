package com.grydfynd.financial.documents.repository;

import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FinancialDocumentRepository extends JpaRepository<FinancialDocument, UUID> {

    Optional<FinancialDocument> findByDocumentTypeAndSourceEventTypeAndSourceEventId(
            FinancialDocumentType documentType,
            String sourceEventType,
            UUID sourceEventId
    );

    @Query("""
        SELECT fd FROM FinancialDocument fd
        JOIN FETCH fd.tenant t
        LEFT JOIN FETCH fd.booking b
        WHERE fd.id = :id
        """)
    Optional<FinancialDocument> findByIdWithDetails(@Param("id") UUID id);

    List<FinancialDocument> findAllByBookingIdOrderByIssuedAtAsc(UUID bookingId);

    @Query("""
        SELECT fd FROM FinancialDocument fd
        WHERE fd.tenant.id = :tenantId
          AND (:docType IS NULL OR fd.documentType = :docType)
          AND (:status IS NULL OR fd.documentStatus = :status)
        ORDER BY fd.issuedAt DESC, fd.createdAt DESC
        """)
    Page<FinancialDocument> findTenantDocuments(
            @Param("tenantId") UUID tenantId,
            @Param("docType") FinancialDocumentType docType,
            @Param("status") FinancialDocumentStatus status,
            Pageable pageable
    );
}
