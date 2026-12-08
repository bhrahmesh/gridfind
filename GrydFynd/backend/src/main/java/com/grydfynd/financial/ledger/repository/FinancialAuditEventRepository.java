package com.grydfynd.financial.ledger.repository;

import com.grydfynd.financial.ledger.entity.FinancialAuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FinancialAuditEventRepository extends JpaRepository<FinancialAuditEvent, UUID> {

    List<FinancialAuditEvent> findAllByEntityTypeAndEntityIdOrderByCreatedAtAsc(String entityType, UUID entityId);

    Page<FinancialAuditEvent> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);
}
