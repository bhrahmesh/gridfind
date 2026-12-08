package com.grydfynd.inventory.service;

import com.grydfynd.inventory.dto.GroundAvailabilityResponse;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates daily and date-range availability queries.
 */
@Service
public class AvailabilityService {

    private static final int MAX_RANGE_DAYS = 7;

    private final SlotGenerationService slotGenerationService;

    public AvailabilityService(SlotGenerationService slotGenerationService) {
        this.slotGenerationService = slotGenerationService;
    }

    /**
     * Returns availability for a single date.
     */
    public GroundAvailabilityResponse getAvailability(UUID groundId, LocalDate date, boolean ownerPreview) {
        return slotGenerationService.generateForDate(groundId, date, ownerPreview);
    }

    /**
     * Returns availability for a date range (max 7 days).
     *
     * @throws IllegalArgumentException if the range exceeds MAX_RANGE_DAYS
     */
    public List<GroundAvailabilityResponse> getAvailabilityRange(
            UUID groundId, LocalDate fromDate, LocalDate toDate, boolean ownerPreview) {

        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("toDate must not be before fromDate");
        }
        long days = fromDate.until(toDate).getDays() + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new IllegalArgumentException(
                "Date range too large. Maximum " + MAX_RANGE_DAYS + " days per request.");
        }

        List<GroundAvailabilityResponse> results = new ArrayList<>((int) days);
        LocalDate cursor = fromDate;
        while (!cursor.isAfter(toDate)) {
            results.add(slotGenerationService.generateForDate(groundId, cursor, ownerPreview));
            cursor = cursor.plusDays(1);
        }
        return results;
    }
}
