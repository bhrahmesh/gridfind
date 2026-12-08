package com.grydfynd.booking.service;

import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.exception.InvalidBookingStateException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.ReservationType;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/**
 * Handles booking confirmation. Development/test-only workflow guarded by a feature flag
 * and strictly blocked when production profile is active.
 */
@Service
public class BookingConfirmationService {

    private static final Logger log = LoggerFactory.getLogger(BookingConfirmationService.class);

    @Value("${grydfynd.booking.dev-confirmation-enabled:false}")
    private boolean devConfirmationEnabled;

    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Environment environment;

    public BookingConfirmationService(
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            ReservationAuditEventRepository auditRepository,
            UserRepository userRepository,
            ApplicationEventPublisher eventPublisher,
            Environment environment) {
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.auditRepository = auditRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.environment = environment;
    }

    /**
     * Confirms a held booking (dev-only). Validates state machine and acquires pessimistic row lock.
     */
    @Transactional
    public BookingDetails confirmBooking(UUID bookingId, UUID actorUserId) {
        boolean isProd = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (isProd || !devConfirmationEnabled) {
            throw new AccessDeniedException(
                "Direct dev confirmation is disabled. Complete verified payment checkout instead.");
        }

        BookingDetails booking = bookingDetailsRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        // Ownership check (null-safe for guest bookings)
        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(actorUserId)) {
            throw new SecurityException("Access denied: This booking does not belong to you.");
        }

        InventoryReservation reservation = reservationRepository.findByIdForUpdate(booking.getReservation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

        // Lazy expiry: if the hold has expired, mark it now
        if (reservation.getReservationStatus() == ReservationStatus.HELD
                && reservation.getExpiresAt() != null
                && Instant.now().isAfter(reservation.getExpiresAt())) {
            reservation.setReservationStatus(ReservationStatus.EXPIRED);
            reservation.setUpdatedAt(Instant.now());
            reservationRepository.save(reservation);
            recordAudit(reservation, ReservationStatus.HELD, ReservationStatus.EXPIRED, actorUserId, ActorType.SYSTEM, "Hold expired on lazy check", null);
            throw new InvalidBookingStateException("Your hold has expired. Please create a new booking.");
        }

        // State machine validation
        if (reservation.getReservationStatus() != ReservationStatus.HELD) {
            throw new InvalidBookingStateException(
                "Cannot confirm booking in state: " + reservation.getReservationStatus());
        }

        // Transition: HELD → CONFIRMED
        ReservationStatus previousStatus = reservation.getReservationStatus();
        reservation.setReservationStatus(ReservationStatus.CONFIRMED);
        reservation.setReservationType(ReservationType.BOOKING_CONFIRMED);
        reservation.setExpiresAt(null); // confirmed bookings don't expire
        reservation.setUpdatedAt(Instant.now());
        reservationRepository.save(reservation);

        // Update booking details
        booking.setConfirmedAt(Instant.now());
        booking.setUpdatedAt(Instant.now());
        BookingDetails saved = bookingDetailsRepository.save(booking);

        // Audit
        recordAudit(reservation, previousStatus, ReservationStatus.CONFIRMED, actorUserId, ActorType.USER, "Dev-mode confirmation", null);

        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.BOOKING_CONFIRMED,
                reservation.getTenant().getId(),
                reservation.getGround().getVenue().getId(),
                reservation.getGround().getId(),
                reservation.getId(),
                reservation.getStartTime(),
                reservation.getEndTime()
        ));

        log.info("Booking confirmed [bookingId={}, reservationId={}, groundId={}]",
                bookingId, reservation.getId(), reservation.getGround().getId());

        return saved;
    }

    private void recordAudit(InventoryReservation reservation,
                              ReservationStatus prev, ReservationStatus next,
                              UUID actorUserId, ActorType actorType,
                              String reason, String correlationId) {
        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(prev != null ? prev.name() : null);
        event.setNewStatus(next.name());
        if (actorUserId != null) {
            event.setActorUser(userRepository.getReferenceById(actorUserId));
        }
        event.setActorType(actorType);
        event.setReason(reason);
        event.setCorrelationId(correlationId);
        auditRepository.save(event);
    }
}
