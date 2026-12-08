package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.Ground;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface GroundRepository extends JpaRepository<Ground, UUID> {

    @Query("SELECT g FROM Ground g JOIN FETCH g.sport WHERE g.venue.id = :venueId AND g.deletedAt IS NULL ORDER BY g.createdAt ASC")
    List<Ground> findAllByVenueIdActive(UUID venueId);

    @Query("SELECT g FROM Ground g JOIN FETCH g.venue JOIN FETCH g.sport WHERE g.id = :id AND g.deletedAt IS NULL")
    Optional<Ground> findByIdActive(UUID id);

    boolean existsByVenueIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID venueId, String name);

    boolean existsByVenueIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(UUID venueId, String name, UUID id);

    long countByTenantIdAndDeletedAtIsNull(UUID tenantId);
}
