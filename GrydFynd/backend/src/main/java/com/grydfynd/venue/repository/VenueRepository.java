package com.grydfynd.venue.repository;

import com.grydfynd.venue.entity.Venue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;

@Repository
public interface VenueRepository extends JpaRepository<Venue, UUID> {

    @Query("SELECT v FROM Venue v WHERE v.tenant.id = :tenantId AND v.deletedAt IS NULL ORDER BY v.createdAt DESC")
    List<Venue> findAllByTenantIdActive(UUID tenantId);

    @Query("SELECT v FROM Venue v LEFT JOIN FETCH v.amenities WHERE v.id = :id AND v.deletedAt IS NULL")
    Optional<Venue> findByIdActive(UUID id);

    boolean existsBySlugAndDeletedAtIsNull(String slug);

    boolean existsBySlugAndIdNotAndDeletedAtIsNull(String slug, UUID id);

    @Modifying
    @Query(value = """
        UPDATE venues
        SET location = CASE
            WHEN CAST(:lng AS DOUBLE PRECISION) IS NOT NULL AND CAST(:lat AS DOUBLE PRECISION) IS NOT NULL
            THEN ST_SetSRID(ST_MakePoint(CAST(:lng AS DOUBLE PRECISION), CAST(:lat AS DOUBLE PRECISION)), 4326)::geography
            ELSE NULL
        END
        WHERE id = :venueId
        """, nativeQuery = true)
    void syncLocation(@Param("venueId") UUID venueId,
                      @Param("lng") BigDecimal longitude,
                      @Param("lat") BigDecimal latitude);
}
