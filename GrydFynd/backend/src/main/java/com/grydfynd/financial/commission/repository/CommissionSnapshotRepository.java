package com.grydfynd.financial.commission.repository;

import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CommissionSnapshotRepository extends JpaRepository<CommissionSnapshot, UUID> {

    Optional<CommissionSnapshot> findByPaymentRecordId(UUID paymentRecordId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM CommissionSnapshot cs WHERE cs.paymentRecord.id = :paymentRecordId")
    Optional<CommissionSnapshot> findByPaymentRecordIdForUpdate(@Param("paymentRecordId") UUID paymentRecordId);

    List<CommissionSnapshot> findAllByBookingIdOrderByCreatedAtAsc(UUID bookingId);

    Page<CommissionSnapshot> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);
}
