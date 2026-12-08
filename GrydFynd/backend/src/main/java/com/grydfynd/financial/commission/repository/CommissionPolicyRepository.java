package com.grydfynd.financial.commission.repository;

import com.grydfynd.financial.commission.entity.CommissionPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface CommissionPolicyRepository extends JpaRepository<CommissionPolicy, UUID> {

    @Query("""
        SELECT cp FROM CommissionPolicy cp
        WHERE cp.active = TRUE
          AND (cp.tenant.id = :tenantId OR cp.tenant IS NULL)
          AND cp.effectiveFrom <= :atTime
          AND (cp.effectiveUntil IS NULL OR cp.effectiveUntil > :atTime)
        ORDER BY CASE WHEN cp.tenant IS NOT NULL THEN 0 ELSE 1 END ASC,
                 cp.policyVersion DESC,
                 cp.effectiveFrom DESC
        """)
    List<CommissionPolicy> findEffectivePolicies(
            @Param("tenantId") UUID tenantId,
            @Param("atTime") Instant atTime
    );

    @Query("""
        SELECT cp FROM CommissionPolicy cp
        WHERE (:tenantId IS NULL AND cp.tenant IS NULL)
           OR (:tenantId IS NOT NULL AND cp.tenant.id = :tenantId)
        ORDER BY cp.effectiveFrom DESC, cp.policyVersion DESC
        """)
    List<CommissionPolicy> findByTenantScope(@Param("tenantId") UUID tenantId);
}
