package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.WebhookEvent;
import com.grydfynd.payment.enums.WebhookEventStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WebhookEvent w WHERE w.id = :id")
    Optional<WebhookEvent> findByIdForUpdate(@Param("id") UUID id);

    Optional<WebhookEvent> findByGatewayNameAndDedupKey(String gatewayName, String dedupKey);

    @Query("""
        SELECT w.id FROM WebhookEvent w
        WHERE w.status IN :statuses
          AND w.retryCount < w.maxRetries
          AND (w.nextRetryAt IS NULL OR w.nextRetryAt <= :now)
        ORDER BY w.receivedAt ASC
        LIMIT :batchSize
        """)
    List<UUID> findPendingEventIds(
            @Param("statuses") Collection<WebhookEventStatus> statuses,
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );
}
