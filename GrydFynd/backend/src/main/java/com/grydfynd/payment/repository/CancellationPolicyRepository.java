package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.CancellationPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CancellationPolicyRepository extends JpaRepository<CancellationPolicy, UUID> {
    Optional<CancellationPolicy> findByTenantId(UUID tenantId);
}
