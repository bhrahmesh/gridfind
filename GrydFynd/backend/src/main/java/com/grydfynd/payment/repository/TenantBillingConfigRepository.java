package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.TenantBillingConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface TenantBillingConfigRepository extends JpaRepository<TenantBillingConfig, UUID> {

    Optional<TenantBillingConfig> findByTenantId(UUID tenantId);
}
