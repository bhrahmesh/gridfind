package com.grydfynd.venue.service;

import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.venue.dto.OperatingHoursBatchRequest;
import com.grydfynd.venue.dto.OperatingHoursItemDto;
import com.grydfynd.venue.dto.OperatingHoursResponse;
import com.grydfynd.venue.entity.OperatingHours;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.repository.OperatingHoursRepository;
import com.grydfynd.venue.repository.VenueRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OperatingHoursService {

    private final OperatingHoursRepository operatingHoursRepository;
    private final VenueRepository venueRepository;
    private final VenueService venueService;
    private final ApplicationEventPublisher eventPublisher;

    public OperatingHoursService(OperatingHoursRepository operatingHoursRepository,
                                 VenueRepository venueRepository,
                                 VenueService venueService,
                                 ApplicationEventPublisher eventPublisher) {
        this.operatingHoursRepository = operatingHoursRepository;
        this.venueRepository = venueRepository;
        this.venueService = venueService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public List<OperatingHoursResponse> setVenueOperatingHours(UUID userId, UUID venueId, OperatingHoursBatchRequest request) {
        Venue venue = venueRepository.findByIdActive(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found"));

        venueService.verifyTenantAccess(userId, venue.getTenant().getId(), true);

        // Validate time intervals and overlapping windows per day
        Map<Short, List<OperatingHoursItemDto>> byDay = new HashMap<>();
        for (OperatingHoursItemDto item : request.getSchedule()) {
            if (item.getDayOfWeek() < 1 || item.getDayOfWeek() > 7) {
                throw new IllegalArgumentException("Day of week must be between 1 and 7.");
            }

            if (!item.isClosed()) {
                if (item.getOpenTime() == null || item.getCloseTime() == null) {
                    throw new IllegalArgumentException("Open and close times are required for open days.");
                }
                if (!item.getOpenTime().isBefore(item.getCloseTime())) {
                    throw new IllegalArgumentException("Opening time must be strictly before closing time for day " + item.getDayOfWeek());
                }
            }
            byDay.computeIfAbsent(item.getDayOfWeek(), k -> new ArrayList<>()).add(item);
        }

        // Check for overlaps within each day
        for (Map.Entry<Short, List<OperatingHoursItemDto>> entry : byDay.entrySet()) {
            List<OperatingHoursItemDto> dayItems = entry.getValue();
            List<OperatingHoursItemDto> openItems = dayItems.stream().filter(i -> !i.isClosed()).collect(Collectors.toList());
            for (int i = 0; i < openItems.size(); i++) {
                for (int j = i + 1; j < openItems.size(); j++) {
                    OperatingHoursItemDto a = openItems.get(i);
                    OperatingHoursItemDto b = openItems.get(j);
                    if (a.getOpenTime().isBefore(b.getCloseTime()) && b.getOpenTime().isBefore(a.getCloseTime())) {
                        throw new IllegalArgumentException("Overlapping operating hours detected for day " + entry.getKey());
                    }
                }
            }
        }

        // Clean out existing and save new schedule
        operatingHoursRepository.deleteAllByVenueIdAndGroundIsNull(venueId);

        List<OperatingHours> entities = new ArrayList<>();
        for (OperatingHoursItemDto item : request.getSchedule()) {
            OperatingHours oh = new OperatingHours(
                    venue,
                    null,
                    item.getDayOfWeek(),
                    item.getOpenTime(),
                    item.getCloseTime(),
                    item.isClosed()
            );
            entities.add(oh);
        }

        List<OperatingHours> saved = operatingHoursRepository.saveAll(entities);
        eventPublisher.publishEvent(CalendarChangedEvent.forVenueConfig(
                venue.getTenant().getId(), venue.getId(), null));
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<OperatingHoursResponse> getVenueOperatingHours(UUID userId, UUID venueId) {
        Venue venue = venueRepository.findByIdActive(venueId)
                .orElseThrow(() -> new ResourceNotFoundException("Venue not found"));

        venueService.verifyTenantAccess(userId, venue.getTenant().getId(), false);

        List<OperatingHours> hours = operatingHoursRepository.findAllByVenueId(venueId);
        return hours.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    public OperatingHoursResponse mapToResponse(OperatingHours oh) {
        String dayName = DayOfWeek.of(oh.getDayOfWeek()).getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        return new OperatingHoursResponse(
                oh.getId(),
                oh.getVenue().getId(),
                oh.getGround() != null ? oh.getGround().getId() : null,
                oh.getDayOfWeek(),
                dayName,
                oh.getOpenTime(),
                oh.getCloseTime(),
                oh.isClosed()
        );
    }
}
