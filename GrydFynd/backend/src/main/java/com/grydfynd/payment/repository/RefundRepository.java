package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.RefundReason;
import com.grydfynd.payment.enums.RefundStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
public interface RefundRepository extends JpaRepository<Refund, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Refund r WHERE r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") UUID id);

    Optional<Refund> findByPaymentRecordIdAndIdempotencyKey(UUID paymentRecordId, String idempotencyKey);

    Optional<Refund> findByGatewayProviderAndGatewayRefundId(String gatewayProvider, String gatewayRefundId);

    Optional<Refund> findByRefundReference(String refundReference);

    Optional<Refund> findByCompensationId(UUID compensationId);

    @Query("""
        SELECT r FROM Refund r
        JOIN FETCH r.booking b
        JOIN FETCH r.paymentRecord pr
        LEFT JOIN FETCH r.requestedByUser
        WHERE r.id = :id
        """)
    Optional<Refund> findByIdWithDetails(@Param("id") UUID id);

    @Query("""
        SELECT r FROM Refund r
        JOIN FETCH r.paymentRecord pr
        LEFT JOIN FETCH r.requestedByUser
        WHERE r.booking.id = :bookingId
        ORDER BY r.createdAt ASC
        """)
    List<Refund> findAllByBookingIdWithDetailsOrderByCreatedAtAsc(@Param("bookingId") UUID bookingId);

    @Query("""
        SELECT COALESCE(SUM(r.amountPaise), 0) FROM Refund r
        WHERE r.paymentRecord.id = :paymentRecordId
          AND r.refundStatus <> com.grydfynd.payment.enums.RefundStatus.FAILED
        """)
    int sumReservedAndProcessedByPaymentRecordId(@Param("paymentRecordId") UUID paymentRecordId);

    @Query("""
        SELECT COALESCE(SUM(r.amountPaise), 0) FROM Refund r
        WHERE r.paymentRecord.id = :paymentRecordId
          AND r.refundStatus = com.grydfynd.payment.enums.RefundStatus.PROCESSED
        """)
    int sumProcessedByPaymentRecordId(@Param("paymentRecordId") UUID paymentRecordId);

    @Query("""
        SELECT r FROM Refund r
        JOIN FETCH r.booking b
        JOIN FETCH b.reservation res
        JOIN FETCH res.ground g
        JOIN FETCH g.venue v
        JOIN FETCH r.paymentRecord pr
        LEFT JOIN FETCH r.requestedByUser
        WHERE r.tenant.id = :tenantId
          AND (:venueId IS NULL OR v.id = :venueId)
          AND (:groundId IS NULL OR g.id = :groundId)
          AND (:status IS NULL OR r.refundStatus = :status)
          AND (:reason IS NULL OR r.refundReason = :reason)
          AND (:method IS NULL OR r.refundMethod = :method)
          AND r.requestedAt >= COALESCE(:fromTs, r.requestedAt)
          AND r.requestedAt <= COALESCE(:toTs, r.requestedAt)
        ORDER BY r.createdAt DESC, r.id DESC
        """)
    Page<Refund> findTenantRefunds(
            @Param("tenantId") UUID tenantId,
            @Param("venueId") UUID venueId,
            @Param("groundId") UUID groundId,
            @Param("status") RefundStatus status,
            @Param("reason") RefundReason reason,
            @Param("method") PaymentMethod method,
            @Param("fromTs") Instant fromTs,
            @Param("toTs") Instant toTs,
            Pageable pageable
    );

    @Query("""
        SELECT COUNT(r) FROM Refund r
        WHERE r.refundStatus IN (
            com.grydfynd.payment.enums.RefundStatus.REQUESTED,
            com.grydfynd.payment.enums.RefundStatus.PROCESSING,
            com.grydfynd.payment.enums.RefundStatus.RECONCILIATION_REQUIRED
        )
        """)
    long countPendingOrUnresolved();

    long countByRefundStatus(RefundStatus status);

    @Query("SELECT COALESCE(SUM(r.amountPaise), 0) FROM Refund r WHERE r.paymentRecord.id = :paymentRecordId AND r.refundStatus = com.grydfynd.payment.enums.RefundStatus.PROCESSED")
    long sumProcessedRefundsByPaymentRecordId(@Param("paymentRecordId") UUID paymentRecordId);

    List<Refund> findAllByPaymentRecordIdOrderByCreatedAtAsc(UUID paymentRecordId);

    @Query("""
        SELECT r FROM Refund r
        JOIN FETCH r.booking b
        JOIN FETCH r.paymentRecord pr
        WHERE r.tenant.id = :tenantId
        ORDER BY r.createdAt DESC
        """)
    List<Refund> findAllByTenantIdWithDetails(@Param("tenantId") UUID tenantId);
}
