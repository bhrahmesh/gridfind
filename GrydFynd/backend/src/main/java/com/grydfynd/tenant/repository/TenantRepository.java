package com.grydfynd.tenant.repository;

import com.grydfynd.tenant.entity.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    @Query("SELECT t FROM Tenant t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<Tenant> findByIdActive(UUID id);

    @Query("SELECT t FROM Tenant t WHERE t.owner.id = :ownerId AND t.deletedAt IS NULL")
    List<Tenant> findAllByOwnerIdActive(UUID ownerId);
}
