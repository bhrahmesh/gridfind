package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.BookingCancellationPolicySnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BookingCancellationPolicySnapshotRepository extends JpaRepository<BookingCancellationPolicySnapshot, UUID> {
    Optional<BookingCancellationPolicySnapshot> findByBookingId(UUID bookingId);
}
