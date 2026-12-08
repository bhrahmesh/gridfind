package com.grydfynd.inventory.repository;

import com.grydfynd.inventory.entity.MaintenanceDetails;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MaintenanceDetailsRepository extends JpaRepository<MaintenanceDetails, UUID> {

    @Query("""
        SELECT md FROM MaintenanceDetails md
        JOIN FETCH md.reservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        JOIN FETCH md.createdBy cb
        LEFT JOIN FETCH md.updatedBy ub
        LEFT JOIN FETCH md.releasedBy rb
        WHERE r.id = :reservationId
        """)
    Optional<MaintenanceDetails> findByReservationIdWithDetails(@Param("reservationId") UUID reservationId);

    @Query("""
        SELECT md FROM MaintenanceDetails md
        JOIN FETCH md.reservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        JOIN FETCH md.createdBy cb
        LEFT JOIN FETCH md.updatedBy ub
        LEFT JOIN FETCH md.releasedBy rb
        WHERE g.id = :groundId
          AND (:includeReleased = TRUE OR r.reservationStatus = 'MAINTENANCE')
          AND (:hasFrom = FALSE OR r.endTime > :from)
          AND (:hasTo = FALSE OR r.startTime < :to)
        ORDER BY r.startTime ASC, r.id ASC
        """)
    List<MaintenanceDetails> findByGroundIdAndRange(
            @Param("groundId") UUID groundId,
            @Param("hasFrom") boolean hasFrom,
            @Param("from") Instant from,
            @Param("hasTo") boolean hasTo,
            @Param("to") Instant to,
            @Param("includeReleased") boolean includeReleased
    );
}
