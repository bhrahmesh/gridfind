package com.grydfynd.inventory.repository;

import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InventoryReservation r WHERE r.id = :id")
    Optional<InventoryReservation> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
        SELECT r FROM InventoryReservation r
        WHERE r.ground.id = :groundId
          AND r.id <> :excludeId
          AND r.reservationStatus IN :blockingStatuses
          AND r.startTime < :windowEnd
          AND r.endTime   > :windowStart
        """)
    List<InventoryReservation> findBlockingReservationsExcluding(
        @Param("groundId")         UUID groundId,
        @Param("excludeId")        UUID excludeId,
        @Param("blockingStatuses") List<ReservationStatus> blockingStatuses,
        @Param("windowStart")      Instant windowStart,
        @Param("windowEnd")        Instant windowEnd
    );

    /**
     * Returns all blocking reservations for a ground that overlap
     * the given time window [startTime, endTime).
     * Uses half-open interval logic: existing.startTime < windowEnd AND existing.endTime > windowStart.
     */
    @Query("""
        SELECT r FROM InventoryReservation r
        WHERE r.ground.id = :groundId
          AND r.reservationStatus IN :blockingStatuses
          AND r.startTime < :windowEnd
          AND r.endTime   > :windowStart
        """)
    List<InventoryReservation> findBlockingReservations(
        @Param("groundId")       UUID groundId,
        @Param("blockingStatuses") List<ReservationStatus> blockingStatuses,
        @Param("windowStart")    Instant windowStart,
        @Param("windowEnd")      Instant windowEnd
    );

    @Query("""
        SELECT r FROM InventoryReservation r
        WHERE r.ground.id IN :groundIds
          AND r.reservationStatus IN :blockingStatuses
          AND r.startTime < :windowEnd
          AND r.endTime   > :windowStart
        """)
    List<InventoryReservation> findBlockingReservationsForGrounds(
        @Param("groundIds")        List<UUID> groundIds,
        @Param("blockingStatuses") List<ReservationStatus> blockingStatuses,
        @Param("windowStart")      Instant windowStart,
        @Param("windowEnd")        Instant windowEnd
    );

    /**
     * Finds HELD reservations that have passed their expiresAt, up to batchSize.
     * Used by the scheduled expiry sweep.
     */
    @Query("""
        SELECT r FROM InventoryReservation r
        JOIN FETCH r.ground g
        JOIN FETCH g.venue v
        WHERE r.reservationStatus = 'HELD'
          AND r.expiresAt IS NOT NULL
          AND r.expiresAt < :now
        ORDER BY r.expiresAt ASC
        LIMIT :batchSize
        """)
    List<InventoryReservation> findExpiredHolds(
        @Param("now")       Instant now,
        @Param("batchSize") int batchSize
    );

    @Query("""
        SELECT r.id FROM InventoryReservation r
        WHERE r.reservationStatus = 'PAYMENT_PENDING'
          AND r.expiresAt IS NOT NULL
          AND r.expiresAt < :now
        ORDER BY r.expiresAt ASC
        LIMIT :batchSize
        """)
    List<UUID> findExpiredPaymentPendingIds(
        @Param("now")       Instant now,
        @Param("batchSize") int batchSize
    );
}
