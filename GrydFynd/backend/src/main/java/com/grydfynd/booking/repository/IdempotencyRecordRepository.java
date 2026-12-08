package com.grydfynd.booking.repository;

import com.grydfynd.booking.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {

    @Query("""
        SELECT ir FROM IdempotencyRecord ir
        WHERE ir.user.id = :userId
          AND ir.operation = :operation
          AND ir.idempotencyKey = :key
        """)
    Optional<IdempotencyRecord> findByUserIdAndOperationAndKey(
        @Param("userId")    UUID userId,
        @Param("operation") String operation,
        @Param("key")       String key
    );

    @Modifying
    @Query("DELETE FROM IdempotencyRecord ir WHERE ir.expiresAt < :now")
    int deleteExpiredRecords(@Param("now") Instant now);
}
