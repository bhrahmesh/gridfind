package com.grydfynd.inventory.service;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.dto.GroundAvailabilityResponse;
import com.grydfynd.inventory.dto.SlotDto;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.SlotStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.entity.PricingRule;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.GroundRepository;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import com.grydfynd.venue.repository.PricingRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Core slot generation engine.
 *
 * <p>Algorithm per day:
 * <ol>
 *   <li>Load ground → validate ACTIVE</li>
 *   <li>Load venue → validate ACTIVE</li>
 *   <li>Convert requested LocalDate to window [dayStart, dayEnd) in venue timezone</li>
 *   <li>Resolve operating hours: ground-level first, fallback to venue-level</li>
 *   <li>If day is closed → return empty list</li>
 *   <li>Generate candidate slots from openTime to closeTime in slotDuration increments</li>
 *   <li>Load all blocking reservations for the ground in the day window (single query)</li>
 *   <li>Load all active pricing rules for the ground (single query)</li>
 *   <li>For each slot: determine PAST / UNAVAILABLE / UNPRICED / AVAILABLE</li>
 * </ol>
 */
@Service
public class SlotGenerationService {

    private static final List<ReservationStatus> BLOCKING_STATUSES = List.of(
        ReservationStatus.HELD,
        ReservationStatus.PAYMENT_PENDING,
        ReservationStatus.CONFIRMED,
        ReservationStatus.MAINTENANCE
    );

    private final GroundRepository groundRepository;
    private final OperatingHoursRepository operatingHoursRepository;
    private final PricingRuleRepository pricingRuleRepository;
    private final InventoryReservationRepository reservationRepository;
    private final PricingCalculationService pricingService;

    public SlotGenerationService(GroundRepository groundRepository,
                                 OperatingHoursRepository operatingHoursRepository,
                                 PricingRuleRepository pricingRuleRepository,
                                 InventoryReservationRepository reservationRepository,
                                 PricingCalculationService pricingService) {
        this.groundRepository = groundRepository;
        this.operatingHoursRepository = operatingHoursRepository;
        this.pricingRuleRepository = pricingRuleRepository;
        this.reservationRepository = reservationRepository;
        this.pricingService = pricingService;
    }

    /**
     * Generate slots for the given ground on the given date.
     * requireOwnerAccess=false → only ACTIVE venues/grounds are shown.
     * requireOwnerAccess=true  → allows DRAFT/MAINTENANCE ground preview (owner dashboard).
     */
    @Transactional(readOnly = true)
    public GroundAvailabilityResponse generateForDate(UUID groundId, LocalDate date, boolean requireOwnerAccess) {

        // ── 1. Load ground ────────────────────────────────────
        Ground ground = groundRepository.findById(groundId)
            .orElseThrow(() -> new ResourceNotFoundException("Ground not found: " + groundId));

        if (!requireOwnerAccess && ground.getGroundStatus() != GroundStatus.ACTIVE) {
            throw new ResourceNotFoundException("Ground not found or not active: " + groundId);
        }

        // ── 2. Load venue ─────────────────────────────────────
        Venue venue = ground.getVenue();
        if (!requireOwnerAccess && venue.getVenueStatus() != VenueStatus.ACTIVE) {
            throw new ResourceNotFoundException("Venue not found or not active");
        }

        ZoneId zoneId = ZoneId.of(venue.getTimezone());

        // ── 3. Day window in UTC Instants ─────────────────────
        ZonedDateTime dayStart = date.atStartOfDay(zoneId);
        ZonedDateTime dayEnd   = date.plusDays(1).atStartOfDay(zoneId);
        Instant windowStart    = dayStart.toInstant();
        Instant windowEnd      = dayEnd.toInstant();

        // ── 4. Resolve operating hours ────────────────────────
        int dayOfWeek = date.getDayOfWeek().getValue(); // 1=Mon..7=Sun
        Optional<OperatingHours> ohOpt = resolveOperatingHours(groundId, venue.getId(), dayOfWeek);

        GroundAvailabilityResponse response = new GroundAvailabilityResponse();
        response.setGroundId(ground.getId());
        response.setGroundName(ground.getName());
        response.setVenueId(venue.getId());
        response.setVenueName(venue.getName());
        response.setDate(date);
        response.setTimezone(venue.getTimezone());
        response.setSlotDurationMinutes(ground.getSlotDurationMinutes());

        // ── 5. Closed day ─────────────────────────────────────
        if (ohOpt.isEmpty() || ohOpt.get().isClosed()) {
            response.setSlots(List.of());
            response.setTotalSlots(0);
            response.setAvailableSlots(0);
            return response;
        }

        OperatingHours oh = ohOpt.get();
        LocalTime openTime  = oh.getOpenTime();
        LocalTime closeTime = oh.getCloseTime();
        int slotMinutes     = ground.getSlotDurationMinutes();

        // ── 6. Generate candidate slots ───────────────────────
        List<ZonedDateTime> candidateStarts = new ArrayList<>();
        ZonedDateTime cursor = date.atTime(openTime).atZone(zoneId);
        ZonedDateTime limit  = date.atTime(closeTime).atZone(zoneId);

        while (!cursor.plusMinutes(slotMinutes).isAfter(limit)) {
            candidateStarts.add(cursor);
            cursor = cursor.plusMinutes(slotMinutes);
        }

        if (candidateStarts.isEmpty()) {
            response.setSlots(List.of());
            response.setTotalSlots(0);
            response.setAvailableSlots(0);
            return response;
        }

        // ── 7. Load blocking reservations for the whole day (1 query) ──
        List<InventoryReservation> blockingReservations =
            reservationRepository.findBlockingReservations(groundId, BLOCKING_STATUSES, windowStart, windowEnd);

        // ── 8. Load all active pricing rules (1 query) ────────
        List<PricingRule> pricingRules = pricingRuleRepository.findAllActiveByGroundId(groundId);

        // ── 9. Build slot DTOs ────────────────────────────────
        Instant now = Instant.now();
        List<SlotDto> slots = new ArrayList<>(candidateStarts.size());
        int available = 0;

        for (ZonedDateTime slotStart : candidateStarts) {
            ZonedDateTime slotEnd = slotStart.plusMinutes(slotMinutes);
            Instant slotStartInstant = slotStart.toInstant();
            Instant slotEndInstant   = slotEnd.toInstant();

            // Past check
            if (slotStartInstant.isBefore(now)) {
                slots.add(new SlotDto(slotStartInstant, slotEndInstant, SlotStatus.PAST, null));
                continue;
            }

            // Overlap check
            boolean blocked = blockingReservations.stream().anyMatch(r ->
                r.getStartTime().isBefore(slotEndInstant) && r.getEndTime().isAfter(slotStartInstant)
            );
            if (blocked) {
                slots.add(new SlotDto(slotStartInstant, slotEndInstant, SlotStatus.UNAVAILABLE, null));
                continue;
            }

            // Pricing check
            Optional<Integer> price = pricingService.calculatePrice(pricingRules, slotStart);
            if (price.isEmpty()) {
                slots.add(new SlotDto(slotStartInstant, slotEndInstant, SlotStatus.UNPRICED, null));
                continue;
            }

            slots.add(new SlotDto(slotStartInstant, slotEndInstant, SlotStatus.AVAILABLE, price.get()));
            available++;
        }

        response.setSlots(slots);
        response.setTotalSlots(slots.size());
        response.setAvailableSlots(available);
        return response;
    }

    // ── Helpers ───────────────────────────────────────────────

    /**
     * Resolve operating hours for the given day.
     * Ground-level hours take priority over venue-level hours.
     */
    private Optional<OperatingHours> resolveOperatingHours(UUID groundId, UUID venueId, int dayOfWeek) {
        // Ground-level
        List<OperatingHours> groundHours = operatingHoursRepository.findAllByGroundId(groundId);
        Optional<OperatingHours> groundMatch = groundHours.stream()
            .filter(oh -> oh.getDayOfWeek() == dayOfWeek)
            .findFirst();
        if (groundMatch.isPresent()) {
            return groundMatch;
        }
        // Fallback to venue-level
        List<OperatingHours> venueHours = operatingHoursRepository.findAllByVenueId(venueId);
        return venueHours.stream()
            .filter(oh -> oh.getDayOfWeek() == dayOfWeek)
            .findFirst();
    }
}
