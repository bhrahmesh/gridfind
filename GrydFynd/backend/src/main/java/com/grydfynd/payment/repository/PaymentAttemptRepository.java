package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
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
public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pa FROM PaymentAttempt pa WHERE pa.id = :id")
    Optional<PaymentAttempt> findByIdForUpdate(@Param("id") UUID id);

    Optional<PaymentAttempt> findByBookingIdAndIdempotencyKey(UUID bookingId, String idempotencyKey);

    Optional<PaymentAttempt> findByGatewayNameAndGatewayOrderId(String gatewayName, String gatewayOrderId);

    Optional<PaymentAttempt> findByGatewayNameAndGatewayPaymentId(String gatewayName, String gatewayPaymentId);

    Optional<PaymentAttempt> findTopByBookingIdOrderByAttemptNumberDesc(UUID bookingId);

    List<PaymentAttempt> findAllByBookingIdOrderByCreatedAtDesc(UUID bookingId);

    Optional<PaymentAttempt> findTopByReservationIdAndStatusInOrderByCreatedAtDesc(
            UUID reservationId,
            Collection<PaymentAttemptStatus> statuses
    );

    @Query("""
        SELECT pa.id FROM PaymentAttempt pa
        WHERE pa.status IN :statuses
          AND (pa.nextRecoveryAt IS NULL OR pa.nextRecoveryAt <= :now)
        ORDER BY pa.nextRecoveryAt ASC NULLS FIRST, pa.createdAt ASC
        LIMIT :batchSize
        """)
    List<UUID> findRecoverableAttemptIds(
            @Param("statuses") Collection<PaymentAttemptStatus> statuses,
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );
}
