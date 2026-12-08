package com.grydfynd.booking.repository;

import com.grydfynd.booking.entity.ReservationAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ReservationAuditEventRepository extends JpaRepository<ReservationAuditEvent, UUID> {

    List<ReservationAuditEvent> findByReservationIdOrderByCreatedAtAsc(UUID reservationId);
}
