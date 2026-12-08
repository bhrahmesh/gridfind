package com.grydfynd.discovery.service;

import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.discovery.dto.*;
import com.grydfynd.discovery.enums.SortMode;
import com.grydfynd.discovery.repository.VenueDiscoveryRepository;
import com.grydfynd.discovery.repository.VenueDiscoveryRepository.CandidateGround;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.service.PricingCalculationService;
import com.grydfynd.venue.dto.AmenityResponse;
import com.grydfynd.venue.dto.SportResponse;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.entity.PricingRule;
import com.grydfynd.venue.repository.AmenityRepository;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import com.grydfynd.venue.repository.PricingRuleRepository;
import com.grydfynd.venue.repository.SportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);

    private static final List<ReservationStatus> BLOCKING_STATUSES = List.of(
            ReservationStatus.HELD,
            ReservationStatus.PAYMENT_PENDING,
            ReservationStatus.CONFIRMED,
            ReservationStatus.MAINTENANCE
    );

    private final VenueDiscoveryRepository discoveryRepository;
    private final SportRepository sportRepository;
    private final AmenityRepository amenityRepository;
    private final OperatingHoursRepository operatingHoursRepository;
    private final PricingRuleRepository pricingRuleRepository;
    private final InventoryReservationRepository reservationRepository;
    private final PricingCalculationService pricingCalculationService;

    public DiscoveryService(VenueDiscoveryRepository discoveryRepository,
                            SportRepository sportRepository,
                            AmenityRepository amenityRepository,
                            OperatingHoursRepository operatingHoursRepository,
                            PricingRuleRepository pricingRuleRepository,
                            InventoryReservationRepository reservationRepository,
                            PricingCalculationService pricingCalculationService) {
        this.discoveryRepository = discoveryRepository;
        this.sportRepository = sportRepository;
        this.amenityRepository = amenityRepository;
        this.operatingHoursRepository = operatingHoursRepository;
        this.pricingRuleRepository = pricingRuleRepository;
        this.reservationRepository = reservationRepository;
        this.pricingCalculationService = pricingCalculationService;
    }

    /**
     * Searches publicly discoverable venues.
     * Mode A: metadata-only SQL pagination.
     * Mode B: availability-aware set-based batch evaluation before pagination.
     */
    @Transactional(readOnly = true)
    public DiscoveryPageResponse searchVenues(VenueSearchRequest req) {
        validateRequest(req);

        log.debug("Discovery search: q={}, city={}, sport={}, hasLocation={}, availabilityAware={}, page={}, size={}",
                req.getQ(), req.getCity(), req.getSport(), req.hasLocation(), req.isAvailabilityAware(), req.getPage(), req.getSize());

        if (!req.isAvailabilityAware()) {
            List<VenueSummaryDto> venues = discoveryRepository.searchVenues(req);
            long total = discoveryRepository.countVenues(req);
            return new DiscoveryPageResponse(venues, req.getPage(), req.getSize(), total, "GENERAL");
        }

        return searchVenuesAvailabilityAware(req);
    }

    private DiscoveryPageResponse searchVenuesAvailabilityAware(VenueSearchRequest req) {
        LocalDate date = LocalDate.parse(req.getDate().trim());
        LocalTime reqStart = LocalTime.parse(req.getStartTime().trim());
        LocalTime reqEnd = LocalTime.parse(req.getEndTime().trim());

        // 1. Fetch all candidate grounds matching metadata filters (1 query)
        List<CandidateGround> candidates = discoveryRepository.findCandidateGrounds(req);
        if (candidates.isEmpty()) {
            return new DiscoveryPageResponse(Collections.emptyList(), req.getPage(), req.getSize(), 0L, "AVAILABILITY_AWARE");
        }

        List<UUID> candidateVenueIds = candidates.stream().map(CandidateGround::venueId).distinct().toList();
        List<UUID> candidateGroundIds = candidates.stream().map(CandidateGround::groundId).distinct().toList();

        // Compute global UTC window across candidate timezones
        Instant minWindowStart = Instant.MAX;
        Instant maxWindowEnd = Instant.MIN;
        for (CandidateGround cg : candidates) {
            ZoneId zoneId = ZoneId.of(cg.timezone());
            Instant s = date.atTime(reqStart).atZone(zoneId).toInstant();
            Instant e = date.atTime(reqEnd).atZone(zoneId).toInstant();
            if (s.isBefore(minWindowStart)) minWindowStart = s;
            if (e.isAfter(maxWindowEnd)) maxWindowEnd = e;
        }

        // 2. Batch load operating hours, pricing rules, and blocking reservations (3 queries total)
        Map<UUID, List<OperatingHours>> ohByVenue = operatingHoursRepository.findAllByVenueIdIn(candidateVenueIds)
                .stream().collect(Collectors.groupingBy(oh -> oh.getVenue().getId()));
        Map<UUID, List<PricingRule>> rulesByGround = pricingRuleRepository.findAllActiveByGroundIdIn(candidateGroundIds)
                .stream().collect(Collectors.groupingBy(pr -> pr.getGround().getId()));
        Map<UUID, List<InventoryReservation>> reservationsByGround = reservationRepository
                .findBlockingReservationsForGrounds(candidateGroundIds, BLOCKING_STATUSES, minWindowStart, maxWindowEnd)
                .stream().collect(Collectors.groupingBy(r -> r.getGround().getId()));

        // 3. Evaluate each candidate ground against Milestone 4 rules
        Instant now = Instant.now();
        int dayOfWeek = date.getDayOfWeek().getValue();
        Map<UUID, List<Integer>> availableGroundMinPricesByVenue = new LinkedHashMap<>();

        for (CandidateGround cg : candidates) {
            Optional<Integer> minSlotPrice = evaluateGroundAvailability(
                    cg, date, reqStart, reqEnd, dayOfWeek, now,
                    ohByVenue.getOrDefault(cg.venueId(), Collections.emptyList()),
                    rulesByGround.getOrDefault(cg.groundId(), Collections.emptyList()),
                    reservationsByGround.getOrDefault(cg.groundId(), Collections.emptyList()),
                    req.getMinPricePaise(),
                    req.getMaxPricePaise()
            );
            if (minSlotPrice.isPresent()) {
                availableGroundMinPricesByVenue
                        .computeIfAbsent(cg.venueId(), k -> new ArrayList<>())
                        .add(minSlotPrice.get());
            }
        }

        if (availableGroundMinPricesByVenue.isEmpty()) {
            return new DiscoveryPageResponse(Collections.emptyList(), req.getPage(), req.getSize(), 0L, "AVAILABILITY_AWARE");
        }

        // 4. Fetch summaries for matching venues, apply available ground count/price, sort & paginate
        List<UUID> matchingVenueIds = new ArrayList<>(availableGroundMinPricesByVenue.keySet());
        List<VenueSummaryDto> summaries = discoveryRepository.findVenueSummariesByIds(matchingVenueIds, req);

        for (VenueSummaryDto dto : summaries) {
            List<Integer> prices = availableGroundMinPricesByVenue.get(dto.getVenueId());
            if (prices != null && !prices.isEmpty()) {
                dto.setEligibleGroundCount(prices.size());
                int minPrice = prices.stream().min(Integer::compareTo).orElse(0);
                dto.setStartingPricePaise(minPrice);
                dto.setStartingPriceDisplay(VenueDiscoveryRepository.formatPaise(minPrice));
                dto.setAvailabilityNote(prices.size() + " ground" + (prices.size() == 1 ? "" : "s")
                        + " open " + reqStart + "–" + reqEnd);
            }
        }

        sortSummaries(summaries, req.getSort(), req.hasLocation());

        long total = summaries.size();
        int fromIndex = Math.min(req.getPage() * req.getSize(), summaries.size());
        int toIndex = Math.min(fromIndex + req.getSize(), summaries.size());
        List<VenueSummaryDto> pageSlice = summaries.subList(fromIndex, toIndex);

        return new DiscoveryPageResponse(pageSlice, req.getPage(), req.getSize(), total, "AVAILABILITY_AWARE");
    }

    private Optional<Integer> evaluateGroundAvailability(
            CandidateGround cg,
            LocalDate date,
            LocalTime reqStart,
            LocalTime reqEnd,
            int dayOfWeek,
            Instant now,
            List<OperatingHours> venueOhList,
            List<PricingRule> rules,
            List<InventoryReservation> blockingReservations,
            Integer minPricePaise,
            Integer maxPricePaise) {

        // Ground-level operating hours override venue-level hours
        Optional<OperatingHours> ohOpt = venueOhList.stream()
                .filter(oh -> oh.getGround() != null && oh.getGround().getId().equals(cg.groundId()) && oh.getDayOfWeek() == dayOfWeek)
                .findFirst();
        if (ohOpt.isEmpty()) {
            ohOpt = venueOhList.stream()
                    .filter(oh -> oh.getGround() == null && oh.getDayOfWeek() == dayOfWeek)
                    .findFirst();
        }
        if (ohOpt.isEmpty() || ohOpt.get().isClosed()) {
            return Optional.empty();
        }

        OperatingHours oh = ohOpt.get();
        if (reqStart.isBefore(oh.getOpenTime()) || reqEnd.isAfter(oh.getCloseTime())) {
            return Optional.empty();
        }

        int slotMinutes = cg.slotDurationMinutes();
        long openOffsetMinutes = Duration.between(oh.getOpenTime(), reqStart).toMinutes();
        long requestedMinutes = Duration.between(reqStart, reqEnd).toMinutes();
        if (openOffsetMinutes < 0 || openOffsetMinutes % slotMinutes != 0
                || requestedMinutes <= 0 || requestedMinutes % slotMinutes != 0) {
            return Optional.empty();
        }

        ZoneId zoneId = ZoneId.of(cg.timezone());
        ZonedDateTime cursor = date.atTime(reqStart).atZone(zoneId);
        ZonedDateTime endZdt = date.atTime(reqEnd).atZone(zoneId);
        int minSlotPrice = Integer.MAX_VALUE;

        while (cursor.isBefore(endZdt)) {
            ZonedDateTime slotEnd = cursor.plusMinutes(slotMinutes);
            Instant slotStartInst = cursor.toInstant();
            Instant slotEndInst = slotEnd.toInstant();

            // Past check
            if (slotStartInst.isBefore(now)) {
                return Optional.empty();
            }

            // Reservation overlap check (half-open [start, end))
            boolean blocked = blockingReservations.stream().anyMatch(r ->
                    r.getStartTime().isBefore(slotEndInst) && r.getEndTime().isAfter(slotStartInst)
            );
            if (blocked) {
                return Optional.empty();
            }

            // Pricing rule check (delegates to Milestone 4 PricingCalculationService)
            Optional<Integer> priceOpt = pricingCalculationService.calculatePrice(rules, cursor);
            if (priceOpt.isEmpty()) {
                return Optional.empty();
            }
            int price = priceOpt.get();
            if (minPricePaise != null && price < minPricePaise) {
                return Optional.empty();
            }
            if (maxPricePaise != null && price > maxPricePaise) {
                return Optional.empty();
            }
            if (price < minSlotPrice) {
                minSlotPrice = price;
            }

            cursor = slotEnd;
        }

        return minSlotPrice == Integer.MAX_VALUE ? Optional.empty() : Optional.of(minSlotPrice);
    }

    private void sortSummaries(List<VenueSummaryDto> list, SortMode sort, boolean hasLocation) {
        Comparator<VenueSummaryDto> byName = Comparator.comparing(VenueSummaryDto::getVenueName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(VenueSummaryDto::getVenueId);

        Comparator<VenueSummaryDto> comparator = switch (sort) {
            case DISTANCE_ASC -> hasLocation
                    ? Comparator.comparing(VenueSummaryDto::getDistanceMeters, Comparator.nullsLast(Double::compareTo)).thenComparing(byName)
                    : byName;
            case PRICE_ASC -> Comparator.comparing(VenueSummaryDto::getStartingPricePaise, Comparator.nullsLast(Integer::compareTo)).thenComparing(byName);
            case PRICE_DESC -> Comparator.comparing(VenueSummaryDto::getStartingPricePaise, Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(byName);
            default -> byName;
        };
        list.sort(comparator);
    }

    private void validateRequest(VenueSearchRequest req) {
        if ((req.getLatitude() != null) != (req.getLongitude() != null)) {
            throw new IllegalArgumentException("Both latitude and longitude must be provided together.");
        }
        if (req.getLatitude() != null && (req.getLatitude() < -90.0 || req.getLatitude() > 90.0)) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90.");
        }
        if (req.getLongitude() != null && (req.getLongitude() < -180.0 || req.getLongitude() > 180.0)) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180.");
        }
        if (req.getRadiusKm() != null && (req.getRadiusKm() < 1.0 || req.getRadiusKm() > 100.0)) {
            throw new IllegalArgumentException("radiusKm must be between 1 and 100.");
        }
        if (req.getMinPricePaise() != null && req.getMinPricePaise() < 0) {
            throw new IllegalArgumentException("minPricePaise must be >= 0.");
        }
        if (req.getMaxPricePaise() != null && req.getMaxPricePaise() < 0) {
            throw new IllegalArgumentException("maxPricePaise must be >= 0.");
        }
        if (req.getMinPricePaise() != null && req.getMaxPricePaise() != null
                && req.getMinPricePaise() > req.getMaxPricePaise()) {
            throw new IllegalArgumentException("minPricePaise cannot exceed maxPricePaise.");
        }

        boolean hasDate = req.getDate() != null && !req.getDate().isBlank();
        boolean hasStart = req.getStartTime() != null && !req.getStartTime().isBlank();
        boolean hasEnd = req.getEndTime() != null && !req.getEndTime().isBlank();
        if (hasDate || hasStart || hasEnd) {
            if (!(hasDate && hasStart && hasEnd)) {
                throw new IllegalArgumentException("date, startTime, and endTime must all be provided together.");
            }
            try {
                LocalDate.parse(req.getDate().trim());
                LocalTime s = LocalTime.parse(req.getStartTime().trim());
                LocalTime e = LocalTime.parse(req.getEndTime().trim());
                if (!s.isBefore(e)) {
                    throw new IllegalArgumentException("startTime must be strictly before endTime.");
                }
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Invalid date (YYYY-MM-DD) or time (HH:mm) format.");
            }
        }
    }

    @Transactional(readOnly = true)
    public VenueDetailDto getPublicVenueDetail(UUID venueId) {
        VenueDetailDto detail = discoveryRepository.findPublicVenueById(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found or not publicly available"));
        detail.setGrounds(discoveryRepository.findPublicGroundsByVenueId(venueId));
        return detail;
    }

    @Transactional(readOnly = true)
    public List<PublicGroundDto> getPublicGrounds(UUID venueId) {
        discoveryRepository.findPublicVenueById(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found or not publicly available"));
        return discoveryRepository.findPublicGroundsByVenueId(venueId);
    }

    @Transactional(readOnly = true)
    public List<SportResponse> getActiveSports() {
        return sportRepository.findAllByActiveTrueOrderBySortOrderAsc().stream()
                .map(s -> new SportResponse(s.getId(), s.getName(), s.getCode(), s.getIcon(), s.getSortOrder()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AmenityResponse> getActiveAmenities() {
        return amenityRepository.findAllByActiveTrueOrderBySortOrderAsc().stream()
                .map(a -> new AmenityResponse(a.getId(), a.getName(), a.getCode(), a.getIcon(), a.getSortOrder()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<String> getPublishedCities() {
        return discoveryRepository.findPublishedCities();
    }
}
