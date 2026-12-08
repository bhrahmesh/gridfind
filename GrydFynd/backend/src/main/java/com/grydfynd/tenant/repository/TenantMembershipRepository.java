package com.grydfynd.tenant.repository;

import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.tenant.entity.TenantMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TenantMembershipRepository extends JpaRepository<TenantMembership, UUID> {

    @Query("SELECT tm FROM TenantMembership tm WHERE tm.tenant.id = :tenantId AND tm.user.id = :userId AND tm.membershipStatus = :status AND tm.deletedAt IS NULL")
    Optional<TenantMembership> findByTenantIdAndUserIdAndStatus(UUID tenantId, UUID userId, MembershipStatus status);

    @Query("SELECT tm FROM TenantMembership tm JOIN FETCH tm.tenant WHERE tm.user.id = :userId AND tm.membershipStatus = 'ACTIVE' AND tm.deletedAt IS NULL")
    List<TenantMembership> findAllByUserIdActive(UUID userId);

    @Query("SELECT tm FROM TenantMembership tm JOIN FETCH tm.user WHERE tm.tenant.id = :tenantId AND tm.membershipStatus = 'ACTIVE' AND tm.deletedAt IS NULL")
    List<TenantMembership> findAllByTenantIdActive(UUID tenantId);
}
