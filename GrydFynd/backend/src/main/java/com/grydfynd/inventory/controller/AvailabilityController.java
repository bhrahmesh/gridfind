package com.grydfynd.inventory.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.inventory.dto.GroundAvailabilityResponse;
import com.grydfynd.inventory.service.AvailabilityService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Public availability API.
 *
 * <p>GET /api/v1/grounds/{groundId}/availability?date=YYYY-MM-DD
 * <p>GET /api/v1/grounds/{groundId}/availability/range?from=YYYY-MM-DD&to=YYYY-MM-DD
 *
 * <p>Both endpoints are publicly accessible for ACTIVE grounds.
 * When called by an authenticated owner, ownerPreview=true allows viewing
 * DRAFT/MAINTENANCE grounds belonging to their tenant.
 */
@RestController
@RequestMapping("/api/v1/grounds/{groundId}/availability")
public class AvailabilityController {

    private final AvailabilityService availabilityService;

    public AvailabilityController(AvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    /**
     * Daily availability.
     * Defaults to today if no date is provided.
     */
    @GetMapping
    public ResponseEntity<GroundAvailabilityResponse> getDailyAvailability(
            @PathVariable UUID groundId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal UserPrincipal principal) {

        LocalDate targetDate = date != null ? date : LocalDate.now();
        boolean ownerPreview = principal != null;

        GroundAvailabilityResponse response =
            availabilityService.getAvailability(groundId, targetDate, ownerPreview);
        return ResponseEntity.ok(response);
    }

    /**
     * Date-range availability (max 7 days).
     */
    @GetMapping("/range")
    public ResponseEntity<List<GroundAvailabilityResponse>> getRangeAvailability(
            @PathVariable UUID groundId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal UserPrincipal principal) {

        boolean ownerPreview = principal != null;
        List<GroundAvailabilityResponse> results =
            availabilityService.getAvailabilityRange(groundId, from, to, ownerPreview);
        return ResponseEntity.ok(results);
    }
}
