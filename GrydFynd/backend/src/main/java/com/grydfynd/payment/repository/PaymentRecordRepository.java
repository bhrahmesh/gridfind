package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.PaymentRecord;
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
public interface PaymentRecordRepository extends JpaRepository<PaymentRecord, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentRecord p WHERE p.id = :id")
    Optional<PaymentRecord> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentRecord p WHERE p.booking.id = :bookingId ORDER BY p.id ASC")
    List<PaymentRecord> findAllByBookingIdForUpdateOrderByIdAsc(@Param("bookingId") UUID bookingId);

    @Query(value = """
        SELECT COALESCE((
            SELECT SUM(pr.amount_paise)
            FROM payment_records pr
            WHERE pr.booking_id = :bookingId
              AND pr.payment_record_status = 'RECORDED'
        ), 0) - COALESCE((
            SELECT SUM(pc.correction_delta_paise)
            FROM payment_corrections pc
            WHERE pc.booking_id = :bookingId
        ), 0)
        """, nativeQuery = true)
    int sumRecordedAmountByBookingId(@Param("bookingId") UUID bookingId);

    @Query("""
        SELECT p FROM PaymentRecord p
        LEFT JOIN FETCH p.recordedByUser
        WHERE p.booking.id = :bookingId
        ORDER BY p.createdAt ASC
        """)
    List<PaymentRecord> findAllByBookingIdOrderByCreatedAtAsc(@Param("bookingId") UUID bookingId);

    Optional<PaymentRecord> findByGatewayNameAndGatewayPaymentId(String gatewayName, String gatewayPaymentId);

    Optional<PaymentRecord> findByPaymentAttemptId(UUID paymentAttemptId);

    @Query(value = """
        SELECT pr.booking_id,
               GREATEST(0, COALESCE(SUM(pr.amount_paise), 0) - COALESCE((
                   SELECT SUM(pc.correction_delta_paise)
                   FROM payment_corrections pc
                   WHERE pc.booking_id = pr.booking_id
               ), 0))
        FROM payment_records pr
        WHERE pr.booking_id IN (:bookingIds)
          AND pr.payment_record_status = 'RECORDED'
        GROUP BY pr.booking_id
        """, nativeQuery = true)
    List<Object[]> sumRecordedAmountsByBookingIdIn(@Param("bookingIds") Collection<UUID> bookingIds);

    @Query("""
        SELECT p FROM PaymentRecord p
        WHERE p.tenant.id = :tenantId
          AND p.paymentRecordStatus = com.grydfynd.payment.enums.PaymentRecordStatus.RECORDED
          AND p.receivedAt >= :from
          AND p.receivedAt < :to
        """)
    List<PaymentRecord> findRecordedByTenantAndReceivedAtBetween(
        @Param("tenantId") UUID tenantId,
        @Param("from") Instant from,
        @Param("to") Instant to
    );

    @Query("""
        SELECT p FROM PaymentRecord p
        JOIN FETCH p.booking b
        JOIN FETCH p.tenant t
        WHERE t.id = :tenantId
        ORDER BY p.createdAt DESC
        """)
    List<PaymentRecord> findAllByTenantIdWithBooking(@Param("tenantId") UUID tenantId);
}
