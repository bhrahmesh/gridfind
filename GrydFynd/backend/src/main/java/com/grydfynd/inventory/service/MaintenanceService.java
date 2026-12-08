package com.grydfynd.inventory.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.exception.InvalidBookingStateException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.MaintenanceBlockResponse;
import com.grydfynd.inventory.dto.UpdateMaintenanceBlockRequest;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.entity.MaintenanceDetails;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.ReservationType;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.repository.MaintenanceDetailsRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.GroundRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Manages ground maintenance blocks on the authoritative inventory_reservations table.
 * PostgreSQL's excl_no_overlapping_reservations GiST exclusion constraint remains
 * the final authority against overlaps with bookings, holds, or other maintenance.
 */
@Service
public class MaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceService.class);

    private static final List<ReservationStatus> BLOCKING_STATUSES = List.of(
            ReservationStatus.HELD,
            ReservationStatus.PAYMENT_PENDING,
            ReservationStatus.CONFIRMED,
            ReservationStatus.MAINTENANCE
    );

    private final InventoryReservationRepository reservationRepository;
    private final MaintenanceDetailsRepository maintenanceDetailsRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final GroundRepository groundRepository;
    private final TenantAccessService tenantAccessService;
    private final ApplicationEventPublisher eventPublisher;

    public MaintenanceService(
            InventoryReservationRepository reservationRepository,
            MaintenanceDetailsRepository maintenanceDetailsRepository,
            ReservationAuditEventRepository auditRepository,
            GroundRepository groundRepository,
            TenantAccessService tenantAccessService,
            ApplicationEventPublisher eventPublisher) {
        this.reservationRepository = reservationRepository;
        this.maintenanceDetailsRepository = maintenanceDetailsRepository;
        this.auditRepository = auditRepository;
        this.groundRepository = groundRepository;
        this.tenantAccessService = tenantAccessService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public MaintenanceBlockResponse createMaintenanceBlock(
            UUID actorUserId, UUID groundId, CreateMaintenanceBlockRequest request) {

        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found: " + groundId));

        Venue venue = ground.getVenue();
        TenantAccessService.AccessContext access =
                tenantAccessService.requireOperationalMutationAccess(actorUserId, ground.getTenant().getId());

        if (ground.getGroundStatus() == GroundStatus.INACTIVE || venue.getVenueStatus() == VenueStatus.INACTIVE) {
            throw new IllegalStateException("Cannot create maintenance on an INACTIVE venue or ground.");
        }

        Instant start = request.getStartTime();
        Instant end = request.getEndTime();
        validateInterval(start, end, true);

        expireStaleHoldsInWindow(groundId, null, start, end, access.user());

        List<InventoryReservation> conflicts = reservationRepository.findBlockingReservations(
                groundId, BLOCKING_STATUSES, start, end);
        if (!conflicts.isEmpty()) {
            InventoryReservation first = conflicts.get(0);
            throw new SlotUnavailableException(
                    "Maintenance interval conflicts with an existing " + first.getReservationStatus()
                            + " reservation (" + first.getStartTime() + " to " + first.getEndTime() + ").");
        }

        Instant now = Instant.now();
        InventoryReservation reservation = new InventoryReservation();
        reservation.setTenant(ground.getTenant());
        reservation.setGround(ground);
        reservation.setStartTime(start);
        reservation.setEndTime(end);
        reservation.setReservationType(ReservationType.MAINTENANCE);
        reservation.setReservationStatus(ReservationStatus.MAINTENANCE);
        reservation.setExpiresAt(null);
        reservation.setCreatedBy(access.user());
        reservation.setNotes(trimOrNull(request.getNotes()));
        reservation.setUpdatedAt(now);

        try {
            reservation = reservationRepository.saveAndFlush(reservation);
        } catch (DataIntegrityViolationException ex) {
            log.warn("GiST exclusion fired during maintenance creation [groundId={}, start={}, end={}]: {}",
                    groundId, start, end, ex.getMessage());
            throw new SlotUnavailableException(
                    "Cannot create maintenance block: requested time overlaps an active booking or maintenance block.");
        }

        MaintenanceDetails details = new MaintenanceDetails();
        details.setReservation(reservation);
        details.setTenant(ground.getTenant());
        details.setReason(request.getReason().trim());
        details.setNotes(trimOrNull(request.getNotes()));
        details.setCreatedBy(access.user());
        details.setUpdatedBy(access.user());
        details.setUpdatedAt(now);
        details = maintenanceDetailsRepository.save(details);

        recordAudit(reservation, null, ReservationStatus.MAINTENANCE, access.user(),
                "Maintenance scheduled: " + details.getReason());

        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.MAINTENANCE_CREATED,
                ground.getTenant().getId(),
                venue.getId(),
                ground.getId(),
                reservation.getId(),
                reservation.getStartTime(),
                reservation.getEndTime()
        ));

        log.info("Maintenance block created [reservationId={}, groundId={}, start={}, end={}]",
                reservation.getId(), groundId, start, end);

        return toResponse(details, reservation, ground, venue);
    }

    @Transactional(readOnly = true)
    public List<MaintenanceBlockResponse> listMaintenanceBlocks(
            UUID actorUserId, UUID groundId, Instant from, Instant to, boolean includeReleased) {

        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found: " + groundId));

        tenantAccessService.requireCalendarReadAccess(actorUserId, ground.getTenant().getId());

        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be strictly before 'to'");
        }

        return maintenanceDetailsRepository.findByGroundIdAndRange(
                        groundId,
                        from != null,
                        from != null ? from : Instant.EPOCH,
                        to != null,
                        to != null ? to : Instant.EPOCH,
                        includeReleased)
                .stream()
                .map(md -> toResponse(md, md.getReservation(), md.getReservation().getGround(), md.getReservation().getGround().getVenue()))
                .toList();
    }

    @Transactional
    public MaintenanceBlockResponse updateMaintenanceBlock(
            UUID actorUserId, UUID reservationId, UpdateMaintenanceBlockRequest request) {

        InventoryReservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance block not found: " + reservationId));

        if (reservation.getReservationType() != ReservationType.MAINTENANCE
                && reservation.getReservationType() != ReservationType.ADMIN_CLOSURE) {
            throw new InvalidBookingStateException("Reservation is not a maintenance block.");
        }

        TenantAccessService.AccessContext access =
                tenantAccessService.requireOperationalMutationAccess(actorUserId, reservation.getTenant().getId());

        if (reservation.getReservationStatus() != ReservationStatus.MAINTENANCE) {
            throw new InvalidBookingStateException(
                    "Cannot modify maintenance block in status: " + reservation.getReservationStatus());
        }

        MaintenanceDetails details = maintenanceDetailsRepository.findByReservationIdWithDetails(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance metadata not found: " + reservationId));

        Instant previousStart = reservation.getStartTime();
        Instant previousEnd = reservation.getEndTime();
        Instant newStart = request.getStartTime() != null ? request.getStartTime() : previousStart;
        Instant newEnd = request.getEndTime() != null ? request.getEndTime() : previousEnd;
        boolean startChanged = !newStart.equals(previousStart);
        validateInterval(newStart, newEnd, startChanged);
        if (!newEnd.isAfter(Instant.now())) {
            throw new IllegalArgumentException("endTime must be in the future");
        }

        expireStaleHoldsInWindow(reservation.getGround().getId(), reservationId, newStart, newEnd, access.user());

        List<InventoryReservation> conflicts = reservationRepository.findBlockingReservationsExcluding(
                reservation.getGround().getId(), reservationId, BLOCKING_STATUSES, newStart, newEnd);
        if (!conflicts.isEmpty()) {
            InventoryReservation first = conflicts.get(0);
            throw new SlotUnavailableException(
                    "Updated maintenance interval conflicts with an existing " + first.getReservationStatus()
                            + " reservation (" + first.getStartTime() + " to " + first.getEndTime() + ").");
        }

        Instant now = Instant.now();
        reservation.setStartTime(newStart);
        reservation.setEndTime(newEnd);
        if (request.getNotes() != null) {
            reservation.setNotes(trimOrNull(request.getNotes()));
            details.setNotes(trimOrNull(request.getNotes()));
        }
        reservation.setUpdatedAt(now);

        try {
            reservation = reservationRepository.saveAndFlush(reservation);
        } catch (DataIntegrityViolationException ex) {
            log.warn("GiST exclusion fired during maintenance update [reservationId={}]: {}",
                    reservationId, ex.getMessage());
            throw new SlotUnavailableException(
                    "Updated maintenance interval overlaps an existing booking or maintenance block.");
        }

        if (request.getReason() != null) {
            String trimmedReason = request.getReason().trim();
            if (trimmedReason.isEmpty()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
            details.setReason(trimmedReason);
        }
        details.setUpdatedBy(access.user());
        details.setUpdatedAt(now);
        details = maintenanceDetailsRepository.save(details);

        recordAudit(reservation, ReservationStatus.MAINTENANCE, ReservationStatus.MAINTENANCE,
                access.user(), "Maintenance updated: " + details.getReason());

        eventPublisher.publishEvent(CalendarChangedEvent.forReservationIntervalUpdate(
                CalendarChangeType.MAINTENANCE_UPDATED,
                reservation.getTenant().getId(),
                reservation.getGround().getVenue().getId(),
                reservation.getGround().getId(),
                reservation.getId(),
                newStart,
                newEnd,
                previousStart,
                previousEnd
        ));

        log.info("Maintenance block updated [reservationId={}, start={}, end={}]",
                reservationId, newStart, newEnd);

        return toResponse(details, reservation, reservation.getGround(), reservation.getGround().getVenue());
    }

    @Transactional
    public MaintenanceBlockResponse releaseMaintenanceBlock(
            UUID actorUserId, UUID reservationId, String releaseReason) {

        InventoryReservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance block not found: " + reservationId));

        if (reservation.getReservationType() != ReservationType.MAINTENANCE
                && reservation.getReservationType() != ReservationType.ADMIN_CLOSURE) {
            throw new InvalidBookingStateException("Reservation is not a maintenance block.");
        }

        TenantAccessService.AccessContext access =
                tenantAccessService.requireOperationalMutationAccess(actorUserId, reservation.getTenant().getId());

        if (reservation.getReservationStatus() == ReservationStatus.CANCELLED) {
            throw new InvalidBookingStateException("Maintenance block is already released.");
        }
        if (reservation.getReservationStatus() != ReservationStatus.MAINTENANCE) {
            throw new InvalidBookingStateException(
                    "Cannot release maintenance block in status: " + reservation.getReservationStatus());
        }

        MaintenanceDetails details = maintenanceDetailsRepository.findByReservationIdWithDetails(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Maintenance metadata not found: " + reservationId));

        Instant now = Instant.now();
        reservation.setReservationStatus(ReservationStatus.CANCELLED);
        reservation.setUpdatedAt(now);
        reservation = reservationRepository.save(reservation);

        String cleanReleaseReason = trimOrNull(releaseReason);
        details.setReleasedAt(now);
        details.setReleasedBy(access.user());
        details.setReleaseReason(cleanReleaseReason);
        details.setUpdatedBy(access.user());
        details.setUpdatedAt(now);
        details = maintenanceDetailsRepository.save(details);

        recordAudit(reservation, ReservationStatus.MAINTENANCE, ReservationStatus.CANCELLED,
                access.user(),
                cleanReleaseReason != null ? "Maintenance released: " + cleanReleaseReason : "Maintenance block released");

        eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                CalendarChangeType.MAINTENANCE_RELEASED,
                reservation.getTenant().getId(),
                reservation.getGround().getVenue().getId(),
                reservation.getGround().getId(),
                reservation.getId(),
                reservation.getStartTime(),
                reservation.getEndTime()
        ));

        log.info("Maintenance block released [reservationId={}, groundId={}]",
                reservationId, reservation.getGround().getId());

        return toResponse(details, reservation, reservation.getGround(), reservation.getGround().getVenue());
    }

    private void validateInterval(Instant start, Instant end, boolean requireFutureStart) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("startTime and endTime are required");
        }
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("startTime must be strictly before endTime");
        }
        if (requireFutureStart && start.isBefore(Instant.now())) {
            throw new IllegalArgumentException("Cannot schedule maintenance in the past");
        }
    }

    private void expireStaleHoldsInWindow(
            UUID groundId, UUID excludeId, Instant start, Instant end, User actor) {
        Instant now = Instant.now();
        List<InventoryReservation> existingHolds = excludeId == null
                ? reservationRepository.findBlockingReservations(groundId, List.of(ReservationStatus.HELD), start, end)
                : reservationRepository.findBlockingReservationsExcluding(
                        groundId, excludeId, List.of(ReservationStatus.HELD), start, end);

        for (InventoryReservation hold : existingHolds) {
            if (hold.getExpiresAt() != null && now.isAfter(hold.getExpiresAt())) {
                hold.setReservationStatus(ReservationStatus.EXPIRED);
                hold.setUpdatedAt(now);
                reservationRepository.saveAndFlush(hold);
                recordAudit(hold, ReservationStatus.HELD, ReservationStatus.EXPIRED, actor,
                        "Lazy expiry during maintenance operation");
                eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                        CalendarChangeType.HOLD_EXPIRED,
                        hold.getTenant().getId(),
                        hold.getGround().getVenue().getId(),
                        hold.getGround().getId(),
                        hold.getId(),
                        hold.getStartTime(),
                        hold.getEndTime()
                ));
            }
        }
    }

    private void recordAudit(
            InventoryReservation reservation,
            ReservationStatus prev,
            ReservationStatus next,
            User actorUser,
            String reason) {
        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(prev != null ? prev.name() : null);
        event.setNewStatus(next.name());
        event.setActorUser(actorUser);
        event.setActorType(ActorType.USER);
        event.setReason(reason);
        auditRepository.save(event);
    }

    private MaintenanceBlockResponse toResponse(
            MaintenanceDetails details, InventoryReservation reservation, Ground ground, Venue venue) {
        ZoneId zoneId = ZoneId.of(venue.getTimezone());
        MaintenanceBlockResponse dto = new MaintenanceBlockResponse();
        dto.setReservationId(reservation.getId());
        dto.setMaintenanceId(details.getId());
        dto.setTenantId(reservation.getTenant().getId());
        dto.setVenueId(venue.getId());
        dto.setVenueName(venue.getName());
        dto.setVenueTimezone(venue.getTimezone());
        dto.setGroundId(ground.getId());
        dto.setGroundName(ground.getName());
        dto.setStartTime(OffsetDateTime.ofInstant(reservation.getStartTime(), zoneId).toString());
        dto.setEndTime(OffsetDateTime.ofInstant(reservation.getEndTime(), zoneId).toString());
        dto.setStatus(reservation.getReservationStatus().name());
        dto.setReason(details.getReason());
        dto.setNotes(details.getNotes());
        dto.setCreatedByUserId(details.getCreatedBy().getId());
        dto.setCreatedByName(details.getCreatedBy().getFullName());
        dto.setUpdatedByName(details.getUpdatedBy() != null ? details.getUpdatedBy().getFullName() : null);
        dto.setReleasedAt(details.getReleasedAt());
        dto.setReleaseReason(details.getReleaseReason());
        dto.setCreatedAt(details.getCreatedAt());
        dto.setUpdatedAt(details.getUpdatedAt());
        return dto;
    }

    private String trimOrNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
