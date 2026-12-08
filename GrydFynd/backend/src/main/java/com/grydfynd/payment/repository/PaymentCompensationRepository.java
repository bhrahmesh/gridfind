package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.PaymentCompensation;
import com.grydfynd.payment.enums.CompensationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentCompensationRepository extends JpaRepository<PaymentCompensation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PaymentCompensation c WHERE c.id = :id")
    Optional<PaymentCompensation> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
        SELECT c FROM PaymentCompensation c
        JOIN FETCH c.paymentRecord
        JOIN FETCH c.tenant
        JOIN FETCH c.booking
        WHERE c.id = :id
        """)
    Optional<PaymentCompensation> findByIdWithDetails(@Param("id") UUID id);

    Optional<PaymentCompensation> findByPaymentRecordId(UUID paymentRecordId);

    List<PaymentCompensation> findAllByBookingIdOrderByCreatedAtDesc(UUID bookingId);

    long countByStatus(CompensationStatus status);
}
