package com.grydfynd.booking.service;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.booking.exception.PriceChangedException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.ReservationType;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.service.PricingCalculationService;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.entity.PricingRule;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.GroundRepository;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import com.grydfynd.venue.repository.PricingRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Single shared domain service responsible for acquiring inventory slots into
 * {@code inventory_reservations}. Reused across online holds and all staff POS
 * / assisted booking channels so no second booking engine is ever introduced.
 *
 * <p>PostgreSQL's GiST exclusion constraint ({@code excl_no_overlapping_reservations})
 * remains the final authoritative concurrency guard.
 */
@Service
public class ReservationAcquisitionService {

    private static final Logger log = LoggerFactory.getLogger(ReservationAcquisitionService.class);
    private static final int WALK_IN_MIN_REMAINING_MINUTES = 15;
    private static final String BOOKING_REF_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final List<ReservationStatus> BLOCKING_STATUSES = List.of(
            ReservationStatus.HELD,
            ReservationStatus.PAYMENT_PENDING,
            ReservationStatus.CONFIRMED,
            ReservationStatus.MAINTENANCE
    );

    private final GroundRepository groundRepository;
    private final OperatingHoursRepository operatingHoursRepository;
    private final PricingRuleRepository pricingRuleRepository;
    private final PricingCalculationService pricingService;
    private final InventoryReservationRepository reservationRepository;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final CancellationPolicyService cancellationPolicyService;
    private final ApplicationEventPublisher eventPublisher;

    public ReservationAcquisitionService(
            GroundRepository groundRepository,
            OperatingHoursRepository operatingHoursRepository,
            PricingRuleRepository pricingRuleRepository,
            PricingCalculationService pricingService,
            InventoryReservationRepository reservationRepository,
            BookingDetailsRepository bookingDetailsRepository,
            ReservationAuditEventRepository auditRepository,
            CancellationPolicyService cancellationPolicyService,
            ApplicationEventPublisher eventPublisher) {
        this.groundRepository = groundRepository;
        this.operatingHoursRepository = operatingHoursRepository;
        this.pricingRuleRepository = pricingRuleRepository;
        this.pricingService = pricingService;
        this.reservationRepository = reservationRepository;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.auditRepository = auditRepository;
        this.cancellationPolicyService = cancellationPolicyService;
        this.eventPublisher = eventPublisher;
    }

    public record SlotValidationResult(
            Ground ground,
            Instant startTime,
            Instant endTime,
            long durationMinutes,
            PricingRule pricingRule,
            int pricePaise,
            boolean available,
            String unavailableReason,
            boolean inProgressWalkInEligible
    ) {}

    public record ConfirmedAcquisitionParams(
            Ground ground,
            Instant startTime,
            Instant endTime,
            BookingSource bookingSource,
            User registeredCustomer,
            String customerName,
            String customerPhone,
            String customerEmail,
            User actorUser,
            String notes,
            String externalPlatformName,
            String externalBookingReference,
            Integer expectedPricePaise,
            String correlationId
    ) {}

    public record HoldAcquisitionParams(
            Ground ground,
            Instant startTime,
            Instant endTime,
            User customerUser,
            int holdDurationMinutes,
            String correlationId
    ) {}

    public Ground loadActiveBookableGround(UUID groundId) {
        Ground ground = groundRepository.findByIdActive(groundId)
                .orElseThrow(() -> new ResourceNotFoundException("Ground not found or inactive"));

        if (ground.getGroundStatus() != GroundStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Ground is not available for booking (status: " + ground.getGroundStatus() + ")");
        }
        if (ground.getVenue().getVenueStatus() != VenueStatus.ACTIVE) {
            throw new IllegalStateException("Venue is not active");
        }
        return ground;
    }

    public SlotValidationResult evaluateQuote(
            Ground ground,
            Instant start,
            Instant end,
            boolean allowInProgressWalkIn) {

        validateBasicInterval(ground, start, end);
        Instant now = Instant.now();
        boolean inProgress = start.isBefore(now) && end.isAfter(now);

        String timeError = checkTimeEligibility(start, end, now, allowInProgressWalkIn);
        if (timeError != null) {
            throw new IllegalArgumentException(timeError);
        }

        validateOperatingHoursWindow(ground, start, end, true);
        PricingRule matchedRule = resolveAuthoritativePricingRule(ground, start);

        // Ignore stale expired HELD rows when checking quote availability
        List<InventoryReservation> blockers = reservationRepository
                .findBlockingReservations(ground.getId(), BLOCKING_STATUSES, start, end)
                .stream()
                .filter(r -> !(r.getReservationStatus() == ReservationStatus.HELD
                        && r.getExpiresAt() != null
                        && now.isAfter(r.getExpiresAt())))
                .toList();

        boolean available = blockers.isEmpty();
        String unavailableReason = available
                ? null
                : "Slot overlaps an active reservation or maintenance block (" + blockers.get(0).getReservationStatus() + ")";

        return new SlotValidationResult(
                ground,
                start,
                end,
                Duration.between(start, end).toMinutes(),
                matchedRule,
                matchedRule.getPricePaise(),
                available,
                unavailableReason,
                inProgress && allowInProgressWalkIn
        );
    }

    public BookingDetails acquireHeldReservation(HoldAcquisitionParams params) {
        Instant now = Instant.now();
        Ground ground = params.ground();
        Instant start = params.startTime();
        Instant end = params.endTime();

        validateBasicInterval(ground, start, end);
        if (start.isBefore(now)) {
            throw new IllegalArgumentException("Cannot book a slot in the past");
        }
        expireStaleHoldsInWindow(ground, start, end, now, "Lazy expiry during hold creation");

        PricingRule matchedRule = resolveAuthoritativePricingRule(ground, start);
        Instant expiresAt = now.plusSeconds(params.holdDurationMinutes() * 60L);

        InventoryReservation reservation = insertReservationGuarded(
                ground,
                start,
                end,
                ReservationType.BOOKING_HOLD,
                ReservationStatus.HELD,
                expiresAt,
                params.customerUser(),
                null
        );

        BookingDetails booking = new BookingDetails();
        booking.setReservation(reservation);
        booking.setTenant(ground.getTenant());
        booking.setCustomer(params.customerUser());
        booking.setCustomerName(params.customerUser().getFullName());
        booking.setCustomerPhone(params.customerUser().getPhone());
        booking.setCustomerEmail(params.customerUser().getEmail());
        booking.setCreatedByUser(params.customerUser());
        booking.setBookingReference(generateUniqueBookingReference());
        booking.setBookingSource(BookingSource.CUSTOMER_APP);
        booking.setCurrency("INR");
        booking.setPriceSnapshotPaise(matchedRule.getPricePaise());
        booking.setPricingRule(matchedRule);
        BookingDetails saved = bookingDetailsRepository.save(booking);
        cancellationPolicyService.capturePolicySnapshot(saved);

        recordAudit(
                reservation,
                null,
                ReservationStatus.HELD,
                params.customerUser(),
                ActorType.USER,
                "Booking hold created",
                params.correlationId()
        );
        return saved;
    }

    public BookingDetails acquireConfirmedReservation(ConfirmedAcquisitionParams params) {
        Instant now = Instant.now();
        Ground ground = params.ground();
        Instant start = params.startTime();
        Instant end = params.endTime();

        validateBasicInterval(ground, start, end);
        boolean allowInProgressWalkIn = params.bookingSource() == BookingSource.WALK_IN;
        String timeError = checkTimeEligibility(start, end, now, allowInProgressWalkIn);
        if (timeError != null) {
            throw new IllegalArgumentException(timeError);
        }

        validateOperatingHoursWindow(ground, start, end, true);
        expireStaleHoldsInWindow(ground, start, end, now, "Lazy expiry during assisted booking");

        PricingRule matchedRule = resolveAuthoritativePricingRule(ground, start);
        int authoritativePricePaise = matchedRule.getPricePaise();

        if (params.expectedPricePaise() != null && params.expectedPricePaise() != authoritativePricePaise) {
            throw new PriceChangedException(
                    "Authoritative slot price changed from ₹" + (params.expectedPricePaise() / 100)
                            + " to ₹" + (authoritativePricePaise / 100) + ". Please review the updated quote before confirming.");
        }

        InventoryReservation reservation = insertReservationGuarded(
                ground,
                start,
                end,
                ReservationType.BOOKING_CONFIRMED,
                ReservationStatus.CONFIRMED,
                null,
                params.actorUser(),
                params.notes()
        );

        BookingDetails booking = new BookingDetails();
        booking.setReservation(reservation);
        booking.setTenant(ground.getTenant());
        booking.setCustomer(params.registeredCustomer());
        booking.setCustomerName(params.customerName());
        booking.setCustomerPhone(params.customerPhone());
        booking.setCustomerEmail(params.customerEmail());
        booking.setCreatedByUser(params.actorUser());
        booking.setBookingReference(generateUniqueBookingReference());
        booking.setBookingSource(params.bookingSource());
        booking.setCurrency("INR");
        booking.setPriceSnapshotPaise(authoritativePricePaise);
        booking.setPricingRule(matchedRule);
        booking.setConfirmedAt(now);
        booking.setOperationalNotes(params.notes());
        booking.setExternalPlatformName(params.externalPlatformName());
        booking.setExternalBookingReference(params.externalBookingReference());
        BookingDetails saved = bookingDetailsRepository.save(booking);
        cancellationPolicyService.capturePolicySnapshot(saved);

        String auditReason = "Assisted booking confirmed (" + params.bookingSource().name() + ")";
        if (params.externalPlatformName() != null && !params.externalPlatformName().isBlank()) {
            auditReason += " [" + params.externalPlatformName() + ": " + params.externalBookingReference() + "]";
        }
        recordAudit(
                reservation,
                null,
                ReservationStatus.CONFIRMED,
                params.actorUser(),
                ActorType.USER,
                auditReason,
                params.correlationId()
        );
        return saved;
    }

    public boolean isInProgressWalkInEligible(Instant slotStart, Instant slotEnd, Instant now) {
        return slotStart.isBefore(now)
                && slotEnd.isAfter(now)
                && !slotEnd.isBefore(now.plusSeconds(WALK_IN_MIN_REMAINING_MINUTES * 60L));
    }

    private void validateBasicInterval(Ground ground, Instant start, Instant end) {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("startTime must be strictly before endTime");
        }
        long durationMinutes = Duration.between(start, end).toMinutes();
        if (durationMinutes != ground.getSlotDurationMinutes()) {
            throw new IllegalArgumentException(
                    "Slot duration must be exactly " + ground.getSlotDurationMinutes() + " minutes");
        }
    }

    private String checkTimeEligibility(Instant start, Instant end, Instant now, boolean allowInProgressWalkIn) {
        if (!end.isAfter(now)) {
            return "Cannot create a booking for a completed historical interval";
        }
        if (start.isBefore(now)) {
            if (!allowInProgressWalkIn) {
                return "Cannot book a slot in the past";
            }
            if (end.isBefore(now.plusSeconds(WALK_IN_MIN_REMAINING_MINUTES * 60L))) {
                return "In-progress walk-in booking requires at least " + WALK_IN_MIN_REMAINING_MINUTES
                        + " minutes remaining in the current slot";
            }
        }
        return null;
    }

    private void validateOperatingHoursWindow(
            Ground ground, Instant start, Instant end, boolean requireConfigured) {
        ZoneId zoneId = ZoneId.of(ground.getVenue().getTimezone());
        ZonedDateTime startLocal = ZonedDateTime.ofInstant(start, zoneId);
        ZonedDateTime endLocal = ZonedDateTime.ofInstant(end, zoneId);

        if (!startLocal.toLocalDate().equals(endLocal.toLocalDate())) {
            throw new IllegalArgumentException("Reservations cannot cross midnight boundaries in venue timezone");
        }

        int dow = startLocal.getDayOfWeek().getValue();
        Optional<OperatingHours> hoursOpt = resolveOperatingHours(ground.getId(), ground.getVenue().getId(), dow);

        if (hoursOpt.isEmpty()) {
            if (requireConfigured) {
                throw new IllegalArgumentException("No operating hours configured for this day");
            }
            return;
        }

        OperatingHours oh = hoursOpt.get();
        if (oh.isClosed()) {
            throw new IllegalArgumentException("Ground is closed on the requested day");
        }

        LocalTime localStart = startLocal.toLocalTime();
        LocalTime localEnd = endLocal.toLocalTime();
        if (localStart.isBefore(oh.getOpenTime()) || localEnd.isAfter(oh.getCloseTime())) {
            throw new IllegalArgumentException(
                    "Requested interval must fall within operating hours (" + oh.getOpenTime() + " - " + oh.getCloseTime() + ")");
        }

        long minutesFromOpen = Duration.between(oh.getOpenTime(), localStart).toMinutes();
        if (minutesFromOpen % ground.getSlotDurationMinutes() != 0) {
            throw new IllegalArgumentException(
                    "Requested startTime must align to " + ground.getSlotDurationMinutes()
                            + "-minute slot boundaries from opening time " + oh.getOpenTime());
        }
    }

    private Optional<OperatingHours> resolveOperatingHours(UUID groundId, UUID venueId, int dayOfWeek) {
        List<OperatingHours> groundHours = operatingHoursRepository.findAllByGroundId(groundId);
        Optional<OperatingHours> groundMatch = groundHours.stream()
                .filter(oh -> oh.getDayOfWeek() == dayOfWeek)
                .findFirst();
        if (groundMatch.isPresent()) {
            return groundMatch;
        }
        List<OperatingHours> venueHours = operatingHoursRepository.findAllByVenueId(venueId);
        return venueHours.stream()
                .filter(oh -> oh.getDayOfWeek() == dayOfWeek)
                .findFirst();
    }

    private void expireStaleHoldsInWindow(
            Ground ground, Instant start, Instant end, Instant now, String auditReason) {
        List<InventoryReservation> staleHolds = reservationRepository
                .findBlockingReservations(ground.getId(), List.of(ReservationStatus.HELD), start, end)
                .stream()
                .filter(r -> r.getExpiresAt() != null && now.isAfter(r.getExpiresAt()))
                .toList();

        for (InventoryReservation stale : staleHolds) {
            stale.setReservationStatus(ReservationStatus.EXPIRED);
            stale.setUpdatedAt(now);
            reservationRepository.save(stale);
            recordAudit(stale, ReservationStatus.HELD, ReservationStatus.EXPIRED, null, ActorType.SYSTEM, auditReason, null);
            eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                    CalendarChangeType.HOLD_EXPIRED,
                    ground.getTenant().getId(),
                    ground.getVenue().getId(),
                    ground.getId(),
                    stale.getId(),
                    stale.getStartTime(),
                    stale.getEndTime()
            ));
        }
    }

    private PricingRule resolveAuthoritativePricingRule(Ground ground, Instant start) {
        ZoneId zoneId = ZoneId.of(ground.getVenue().getTimezone());
        ZonedDateTime slotStartLocal = ZonedDateTime.ofInstant(start, zoneId);
        List<PricingRule> rules = pricingRuleRepository.findAllActiveByGroundId(ground.getId());
        return pricingService.findMatchingRule(rules, slotStartLocal)
                .orElseThrow(() -> new IllegalStateException(
                        "No pricing rule configured for this slot. Please contact the venue."));
    }

    private InventoryReservation insertReservationGuarded(
            Ground ground,
            Instant start,
            Instant end,
            ReservationType type,
            ReservationStatus status,
            Instant expiresAt,
            User createdBy,
            String notes) {
        InventoryReservation reservation = new InventoryReservation();
        reservation.setTenant(ground.getTenant());
        reservation.setGround(ground);
        reservation.setStartTime(start);
        reservation.setEndTime(end);
        reservation.setReservationType(type);
        reservation.setReservationStatus(status);
        reservation.setExpiresAt(expiresAt);
        reservation.setOriginalExpiresAt(expiresAt);
        reservation.setCreatedBy(createdBy);
        reservation.setNotes(notes);

        try {
            InventoryReservation saved = reservationRepository.save(reservation);
            reservationRepository.flush();
            return saved;
        } catch (DataIntegrityViolationException | ConcurrencyFailureException ex) {
            log.warn("GiST exclusion / lock contention fired for groundId={} [{} -> {}]: {}",
                    ground.getId(), start, end, ex.getMessage());
            throw new SlotUnavailableException(
                    "This slot is no longer available. Please choose a different time.");
        }
    }

    private String generateUniqueBookingReference() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder("GF-");
            for (int i = 0; i < 8; i++) {
                sb.append(BOOKING_REF_CHARS.charAt(SECURE_RANDOM.nextInt(BOOKING_REF_CHARS.length())));
            }
            String ref = sb.toString();
            if (bookingDetailsRepository.findByBookingReference(ref).isEmpty()) {
                return ref;
            }
        }
        return "GF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private void recordAudit(
            InventoryReservation reservation,
            ReservationStatus prev,
            ReservationStatus next,
            User actorUser,
            ActorType actorType,
            String reason,
            String correlationId) {
        ReservationAuditEvent event = new ReservationAuditEvent();
        event.setReservation(reservation);
        event.setPreviousStatus(prev != null ? prev.name() : null);
        event.setNewStatus(next.name());
        event.setActorUser(actorUser);
        event.setActorType(actorType);
        event.setReason(reason);
        event.setCorrelationId(correlationId);
        auditRepository.save(event);
    }
}
