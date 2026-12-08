package com.grydfynd.payment.repository;

import com.grydfynd.payment.entity.RefundRequestGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefundRequestGroupRepository extends JpaRepository<RefundRequestGroup, UUID> {
    Optional<RefundRequestGroup> findByBookingIdAndIdempotencyKey(UUID bookingId, String idempotencyKey);
    List<RefundRequestGroup> findAllByBookingIdOrderByCreatedAtDesc(UUID bookingId);
}
