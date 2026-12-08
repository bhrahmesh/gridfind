package com.grydfynd.calendar.service;

import com.grydfynd.calendar.dto.*;
import com.grydfynd.calendar.enums.CalendarEventSource;
import com.grydfynd.calendar.repository.CalendarQueryRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.ReservationType;
import com.grydfynd.payment.enums.BookingPaymentStatus;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.venue.entity.Ground;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.repository.GroundRepository;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import com.grydfynd.venue.repository.VenueRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
public class CalendarQueryService {

    @Value("${grydfynd.calendar.max-range-days:31}")
    private int maxRangeDays;

    @Value("${grydfynd.calendar.max-grounds:50}")
    private int maxGrounds;

    private final TenantAccessService tenantAccessService;
    private final VenueRepository venueRepository;
    private final GroundRepository groundRepository;
    private final OperatingHoursRepository operatingHoursRepository;
    private final CalendarQueryRepository calendarQueryRepository;

    public CalendarQueryService(
            TenantAccessService tenantAccessService,
            VenueRepository venueRepository,
            GroundRepository groundRepository,
            OperatingHoursRepository operatingHoursRepository,
            CalendarQueryRepository calendarQueryRepository) {
        this.tenantAccessService = tenantAccessService;
        this.venueRepository = venueRepository;
        this.groundRepository = groundRepository;
        this.operatingHoursRepository = operatingHoursRepository;
        this.calendarQueryRepository = calendarQueryRepository;
    }

    public record ValidatedCalendarScope(
            TenantAccessService.AccessContext access,
            Venue venue,
            ZoneId zoneId,
            Instant from,
            Instant to,
            List<Ground> selectedGrounds,
            List<UUID> sportIds,
            List<String> statuses,
            List<String> sources
    ) {}

    @Transactional(readOnly = true)
    public ValidatedCalendarScope validateAndResolveScope(
            UUID actorUserId,
            UUID tenantId,
            UUID venueId,
            Instant from,
            Instant to,
            List<UUID> groundIds,
            List<UUID> sportIds,
            List<String> rawStatuses,
            List<String> rawSources) {

        TenantAccessService.AccessContext access =
                tenantAccessService.requireCalendarReadAccess(actorUserId, tenantId);

        if (from == null || to == null) {
            throw new IllegalArgumentException("Both 'from' and 'to' timestamps are required.");
        }
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be strictly before 'to'.");
        }
        Duration requestedDuration = Duration.between(from, to);
        if (requestedDuration.compareTo(Duration.ofDays(maxRangeDays)) > 0) {
            throw new IllegalArgumentException(
                    "Requested calendar range exceeds maximum allowed " + maxRangeDays + " days.");
        }

        Venue venue = resolveAndValidateVenue(tenantId, venueId);
        ZoneId zoneId = ZoneId.of(venue.getTimezone());

        List<Ground> allVenueGrounds = groundRepository.findAllByVenueIdActive(venue.getId());
        Set<UUID> restrictedGroundIds = tenantAccessService.getAssignedGroundIdsIfRestricted(actorUserId, tenantId);
        if (!restrictedGroundIds.isEmpty()) {
            allVenueGrounds = allVenueGrounds.stream()
                    .filter(g -> restrictedGroundIds.contains(g.getId()))
                    .toList();
        }
        List<Ground> selectedGrounds = resolveAndValidateGrounds(tenantId, venue.getId(), allVenueGrounds, groundIds);

        List<String> validatedStatuses = validateStatuses(rawStatuses);
        List<String> validatedSources = validateSources(rawSources);

        return new ValidatedCalendarScope(
                access,
                venue,
                zoneId,
                from,
                to,
                selectedGrounds,
                sportIds != null ? sportIds.stream().distinct().toList() : List.of(),
                validatedStatuses,
                validatedSources
        );
    }

    @Transactional(readOnly = true)
    public CalendarResponse getCalendar(
            UUID actorUserId,
            UUID tenantId,
            UUID venueId,
            Instant from,
            Instant to,
            List<UUID> groundIds,
            List<UUID> sportIds,
            List<String> rawStatuses,
            List<String> rawSources) {

        ValidatedCalendarScope scope = validateAndResolveScope(
                actorUserId, tenantId, venueId, from, to, groundIds, sportIds, rawStatuses, rawSources);

        List<Ground> effectiveGrounds = filterGroundsBySport(scope.selectedGrounds(), scope.sportIds());
        List<UUID> effectiveGroundIds = effectiveGrounds.stream().map(Ground::getId).toList();

        List<CalendarQueryRepository.CalendarReservationRow> rows =
                calendarQueryRepository.findReservationsInRange(
                        tenantId,
                        effectiveGroundIds,
                        scope.from(),
                        scope.to(),
                        scope.sportIds(),
                        scope.statuses(),
                        scope.sources());

        List<OperatingHours> opHours = operatingHoursRepository.findAllByVenueIdIncludingGrounds(scope.venue().getId());

        CalendarResponse response = new CalendarResponse();
        response.setTenantId(tenantId);
        response.setVenueId(scope.venue().getId());
        response.setVenueName(scope.venue().getName());
        response.setVenueTimezone(scope.venue().getTimezone());
        response.setFrom(OffsetDateTime.ofInstant(scope.from(), scope.zoneId()).toString());
        response.setTo(OffsetDateTime.ofInstant(scope.to(), scope.zoneId()).toString());
        response.setServerTime(Instant.now());
        response.setCanMutate(scope.access().canMutateOperations());
        response.setGrounds(effectiveGrounds.stream().map(this::toGroundDto).toList());
        response.setOperatingHours(opHours.stream().map(this::toOperatingWindowDto).toList());
        response.setEvents(rows.stream()
                .map(r -> toEventDto(r, scope.zoneId(), scope.access().canViewCustomerContacts()))
                .toList());
        return response;
    }

    @Transactional(readOnly = true)
    public CalendarEventDetailResponse getEventDetail(UUID actorUserId, UUID tenantId, UUID reservationId) {
        TenantAccessService.AccessContext access =
                tenantAccessService.requireCalendarReadAccess(actorUserId, tenantId);

        CalendarQueryRepository.CalendarEventDetailRow row = calendarQueryRepository.findEventDetail(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Calendar event not found: " + reservationId));

        if (!row.tenantId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Reservation does not belong to this tenant.");
        }
        Set<UUID> restrictedGroundIds = tenantAccessService.getAssignedGroundIdsIfRestricted(actorUserId, tenantId);
        if (!restrictedGroundIds.isEmpty() && !restrictedGroundIds.contains(row.groundId())) {
            throw new AccessDeniedException("Access denied: Ground is outside your assigned ground scope.");
        }

        ZoneId zoneId = ZoneId.of(row.venueTimezone());
        boolean isMaintenance = isMaintenanceRow(row.reservationType(), row.reservationStatus());

        CalendarEventDetailResponse dto = new CalendarEventDetailResponse();
        dto.setReservationId(row.reservationId());
        dto.setBookingId(row.bookingId());
        dto.setBookingReference(row.bookingReference());
        dto.setTenantId(row.tenantId());
        dto.setVenueId(row.venueId());
        dto.setVenueName(row.venueName());
        dto.setVenueTimezone(row.venueTimezone());
        dto.setGroundId(row.groundId());
        dto.setGroundName(row.groundName());
        dto.setSportName(row.sportName());
        dto.setSportCode(row.sportCode());
        dto.setStartTime(OffsetDateTime.ofInstant(row.startTime(), zoneId).toString());
        dto.setEndTime(OffsetDateTime.ofInstant(row.endTime(), zoneId).toString());
        dto.setDurationMinutes(Duration.between(row.startTime(), row.endTime()).toMinutes());
        dto.setStatus(row.reservationStatus());
        dto.setReservationType(row.reservationType());
        dto.setSource(resolveSource(row.bookingSource(), row.reservationType()));
        dto.setPricePaise(isMaintenance ? null : row.priceSnapshotPaise());
        dto.setCurrency(isMaintenance ? null : row.currency());
        dto.setExpiresAt(row.expiresAt() != null ? OffsetDateTime.ofInstant(row.expiresAt(), zoneId).toString() : null);
        dto.setConfirmedAt(row.confirmedAt());
        dto.setCancelledAt(row.cancelledAt());
        dto.setCancellationReason(row.cancellationReason());

        if (!isMaintenance && access.canViewCustomerContacts()) {
            dto.setGuestCustomer(row.guestCustomer());
            dto.setCustomerName(row.customerName());
            dto.setCustomerPhone(row.customerPhone());
            dto.setCustomerEmail(row.customerEmail());
            dto.setExternalPlatformName(row.externalPlatformName());
            dto.setExternalBookingReference(row.externalBookingReference());
            if (row.priceSnapshotPaise() != null) {
                int coll = row.collectedPaise() != null ? row.collectedPaise() : 0;
                int out = Math.max(0, row.priceSnapshotPaise() - coll);
                dto.setCollectedPaise(coll);
                dto.setOutstandingPaise(out);
                dto.setPaymentStatus(BookingPaymentStatus.derive(row.priceSnapshotPaise(), coll).name());
            }
        }

        dto.setMaintenanceReason(row.maintenanceReason());
        dto.setNotes(row.maintenanceNotes() != null ? row.maintenanceNotes() : row.reservationNotes());
        dto.setReleasedAt(row.releasedAt());
        dto.setReleaseReason(row.releaseReason());
        dto.setCreatedByName(row.createdByName());
        dto.setCreatedAt(row.createdAt());
        dto.setUpdatedAt(row.updatedAt());

        boolean canMutate = access.canMutateOperations();
        boolean isHeldOrConfirmed = ReservationStatus.HELD.name().equals(row.reservationStatus())
                || ReservationStatus.CONFIRMED.name().equals(row.reservationStatus());
        boolean isActiveMaintenance = isMaintenance && ReservationStatus.MAINTENANCE.name().equals(row.reservationStatus());

        dto.setCancellable(canMutate && !isMaintenance && row.bookingId() != null && isHeldOrConfirmed);
        dto.setEditableMaintenance(canMutate && isActiveMaintenance);
        dto.setReleasableMaintenance(canMutate && isActiveMaintenance);
        return dto;
    }

    private Venue resolveAndValidateVenue(UUID tenantId, UUID venueId) {
        if (venueId == null) {
            List<Venue> tenantVenues = venueRepository.findAllByTenantIdActive(tenantId);
            if (tenantVenues.isEmpty()) {
                throw new ResourceNotFoundException("No active venues found for tenant: " + tenantId);
            }
            return tenantVenues.get(0);
        }

        Venue venue = venueRepository.findByIdActive(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found: " + venueId));

        if (!venue.getTenant().getId().equals(tenantId)) {
            throw new AccessDeniedException("Access denied: Venue does not belong to this tenant.");
        }
        return venue;
    }

    private List<Ground> resolveAndValidateGrounds(
            UUID tenantId, UUID venueId, List<Ground> allVenueGrounds, List<UUID> requestedGroundIds) {

        if (requestedGroundIds == null || requestedGroundIds.isEmpty()) {
            if (allVenueGrounds.size() > maxGrounds) {
                throw new IllegalArgumentException(
                        "Venue ground count exceeds maximum supported calendar limit of " + maxGrounds);
            }
            return allVenueGrounds;
        }

        List<UUID> distinctIds = requestedGroundIds.stream().distinct().toList();
        if (distinctIds.size() > maxGrounds) {
            throw new IllegalArgumentException(
                    "Requested groundIds count exceeds maximum allowed " + maxGrounds);
        }

        Map<UUID, Ground> venueGroundMap = new LinkedHashMap<>();
        for (Ground g : allVenueGrounds) {
            venueGroundMap.put(g.getId(), g);
        }

        List<Ground> selected = new ArrayList<>(distinctIds.size());
        for (UUID gid : distinctIds) {
            Ground match = venueGroundMap.get(gid);
            if (match == null) {
                Optional<Ground> other = groundRepository.findByIdActive(gid);
                if (other.isPresent()) {
                    if (!other.get().getTenant().getId().equals(tenantId)) {
                        throw new AccessDeniedException("Access denied: Ground does not belong to this tenant.");
                    }
                    throw new IllegalArgumentException("Ground " + gid + " does not belong to venue " + venueId);
                }
                throw new ResourceNotFoundException("Ground not found: " + gid);
            }
            selected.add(match);
        }
        return selected;
    }

    private List<Ground> filterGroundsBySport(List<Ground> grounds, List<UUID> sportIds) {
        if (sportIds == null || sportIds.isEmpty()) {
            return grounds;
        }
        Set<UUID> sportSet = new HashSet<>(sportIds);
        return grounds.stream()
                .filter(g -> sportSet.contains(g.getSport().getId()))
                .toList();
    }

    private List<String> validateStatuses(List<String> rawStatuses) {
        if (rawStatuses == null || rawStatuses.isEmpty()) {
            return List.of();
        }
        List<String> valid = new ArrayList<>();
        for (String s : rawStatuses) {
            if (s == null || s.isBlank()) continue;
            try {
                valid.add(ReservationStatus.valueOf(s.trim().toUpperCase()).name());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unsupported reservation status filter: " + s);
            }
        }
        return valid;
    }

    private List<String> validateSources(List<String> rawSources) {
        if (rawSources == null || rawSources.isEmpty()) {
            return List.of();
        }
        List<String> valid = new ArrayList<>();
        for (String s : rawSources) {
            if (s == null || s.isBlank()) continue;
            try {
                valid.add(CalendarEventSource.valueOf(s.trim().toUpperCase()).name());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unsupported source filter: " + s);
            }
        }
        return valid;
    }

    private CalendarGroundResponse toGroundDto(Ground g) {
        CalendarGroundResponse dto = new CalendarGroundResponse();
        dto.setGroundId(g.getId());
        dto.setName(g.getName());
        dto.setSportId(g.getSport().getId());
        dto.setSportName(g.getSport().getName());
        dto.setSportCode(g.getSport().getCode());
        dto.setSportIcon(g.getSport().getIcon());
        dto.setGroundType(g.getGroundType().name());
        dto.setGroundStatus(g.getGroundStatus().name());
        dto.setSlotDurationMinutes(g.getSlotDurationMinutes());
        dto.setCapacity(g.getCapacity());
        return dto;
    }

    private CalendarOperatingWindowResponse toOperatingWindowDto(OperatingHours oh) {
        CalendarOperatingWindowResponse dto = new CalendarOperatingWindowResponse();
        dto.setGroundId(oh.getGround() != null ? oh.getGround().getId() : null);
        dto.setDayOfWeek(oh.getDayOfWeek());
        dto.setOpenTime(oh.getOpenTime().toString());
        dto.setCloseTime(oh.getCloseTime().toString());
        dto.setClosed(oh.isClosed());
        return dto;
    }

    private CalendarEventResponse toEventDto(
            CalendarQueryRepository.CalendarReservationRow r, ZoneId zoneId, boolean includeFinancials) {
        boolean isMaintenance = isMaintenanceRow(r.reservationType(), r.reservationStatus());
        CalendarEventResponse dto = new CalendarEventResponse();
        dto.setReservationId(r.reservationId());
        dto.setBookingId(r.bookingId());
        dto.setBookingReference(r.bookingReference());
        dto.setGroundId(r.groundId());
        dto.setGroundName(r.groundName());
        dto.setSportId(r.sportId());
        dto.setSportName(r.sportName());
        dto.setSportCode(r.sportCode());
        dto.setStartTime(OffsetDateTime.ofInstant(r.startTime(), zoneId).toString());
        dto.setEndTime(OffsetDateTime.ofInstant(r.endTime(), zoneId).toString());
        dto.setDurationMinutes(Duration.between(r.startTime(), r.endTime()).toMinutes());
        dto.setStatus(r.reservationStatus());
        dto.setReservationType(r.reservationType());
        dto.setSource(resolveSource(r.bookingSource(), r.reservationType()));
        dto.setTitle(buildTitle(r, isMaintenance));
        dto.setPricePaise(isMaintenance ? null : r.priceSnapshotPaise());
        dto.setCurrency(isMaintenance ? null : r.currency());
        if (!isMaintenance && includeFinancials && r.priceSnapshotPaise() != null) {
            int coll = r.collectedPaise() != null ? r.collectedPaise() : 0;
            dto.setPaymentStatus(BookingPaymentStatus.derive(r.priceSnapshotPaise(), coll).name());
        }
        dto.setExpiresAt(r.expiresAt() != null ? OffsetDateTime.ofInstant(r.expiresAt(), zoneId).toString() : null);
        dto.setMaintenanceReason(r.maintenanceReason());
        dto.setCreatedAt(r.createdAt());
        return dto;
    }

    private boolean isMaintenanceRow(String reservationType, String reservationStatus) {
        return ReservationType.MAINTENANCE.name().equals(reservationType)
                || ReservationType.ADMIN_CLOSURE.name().equals(reservationType)
                || ReservationStatus.MAINTENANCE.name().equals(reservationStatus);
    }

    private String resolveSource(String bookingSource, String reservationType) {
        if (bookingSource != null) {
            return bookingSource;
        }
        if (ReservationType.MAINTENANCE.name().equals(reservationType)
                || ReservationType.ADMIN_CLOSURE.name().equals(reservationType)) {
            return CalendarEventSource.MAINTENANCE.name();
        }
        return "UNKNOWN";
    }

    private String buildTitle(CalendarQueryRepository.CalendarReservationRow r, boolean isMaintenance) {
        if (isMaintenance) {
            return r.maintenanceReason() != null && !r.maintenanceReason().isBlank()
                    ? "Maintenance: " + r.maintenanceReason()
                    : "Maintenance Block";
        }
        if (r.bookingReference() != null) {
            return "Booking " + r.bookingReference();
        }
        return "Reservation";
    }
}
