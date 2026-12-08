package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.PaymentCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentCorrectionRepository extends JpaRepository<PaymentCorrection, UUID> {

    Optional<PaymentCorrection> findByPaymentRecordIdAndIdempotencyKey(UUID paymentRecordId, String idempotencyKey);

    List<PaymentCorrection> findAllByPaymentRecordIdOrderByCreatedAtAsc(UUID paymentRecordId);

    List<PaymentCorrection> findAllByBookingIdOrderByCreatedAtAsc(UUID bookingId);

    @Query("SELECT COALESCE(SUM(c.correctionDeltaPaise), 0) FROM PaymentCorrection c WHERE c.paymentRecord.id = :paymentRecordId")
    int sumCorrectionDeltaByPaymentRecordId(@Param("paymentRecordId") UUID paymentRecordId);

    @Query("SELECT COALESCE(SUM(c.correctionDeltaPaise), 0) FROM PaymentCorrection c WHERE c.paymentRecord.id = :paymentRecordId")
    long sumCorrectionsByPaymentRecordId(@Param("paymentRecordId") UUID paymentRecordId);

    List<PaymentCorrection> findAllByTenantId(UUID tenantId);
}
