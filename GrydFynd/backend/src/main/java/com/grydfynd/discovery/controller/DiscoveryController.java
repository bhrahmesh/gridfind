package com.grydfynd.discovery.controller;

import com.grydfynd.discovery.dto.*;
import com.grydfynd.discovery.enums.SortMode;
import com.grydfynd.discovery.service.DiscoveryService;
import com.grydfynd.venue.dto.AmenityResponse;
import com.grydfynd.venue.dto.SportResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Public marketplace discovery endpoints.
 * All GET endpoints here are permit-all (no authentication required).
 */
@RestController
@RequestMapping("/api/v1/discovery")
public class DiscoveryController {

    private final DiscoveryService discoveryService;

    public DiscoveryController(DiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @GetMapping("/sports")
    public ResponseEntity<List<SportResponse>> getSports() {
        return ResponseEntity.ok(discoveryService.getActiveSports());
    }

    @GetMapping("/amenities")
    public ResponseEntity<List<AmenityResponse>> getAmenities() {
        return ResponseEntity.ok(discoveryService.getActiveAmenities());
    }

    @GetMapping("/cities")
    public ResponseEntity<List<String>> getCities() {
        return ResponseEntity.ok(discoveryService.getPublishedCities());
    }

    @GetMapping("/venues")
    public ResponseEntity<DiscoveryPageResponse> searchVenues(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false, defaultValue = "25.0") Double radiusKm,
            @RequestParam(required = false) Integer minPricePaise,
            @RequestParam(required = false) Integer maxPricePaise,
            @RequestParam(required = false) List<UUID> amenityIds,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(required = false, defaultValue = "RELEVANCE") String sort,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "12") int size) {

        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0.");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("size must be between 1 and 50.");
        }

        SortMode sortMode;
        try {
            sortMode = SortMode.valueOf(sort.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid sort mode: " + sort);
        }

        VenueSearchRequest req = new VenueSearchRequest();
        req.setQ(q);
        req.setCity(city);
        req.setSport(sport);
        req.setLatitude(latitude);
        req.setLongitude(longitude);
        req.setRadiusKm(radiusKm);
        req.setMinPricePaise(minPricePaise);
        req.setMaxPricePaise(maxPricePaise);
        req.setAmenityIds(amenityIds);
        req.setDate(date);
        req.setStartTime(startTime);
        req.setEndTime(endTime);
        req.setSort(sortMode);
        req.setPage(page);
        req.setSize(size);

        return ResponseEntity.ok(discoveryService.searchVenues(req));
    }

    @GetMapping("/venues/{venueId}")
    public ResponseEntity<VenueDetailDto> getVenueDetail(@PathVariable UUID venueId) {
        return ResponseEntity.ok(discoveryService.getPublicVenueDetail(venueId));
    }

    @GetMapping("/venues/{venueId}/grounds")
    public ResponseEntity<List<PublicGroundDto>> getVenueGrounds(@PathVariable UUID venueId) {
        return ResponseEntity.ok(discoveryService.getPublicGrounds(venueId));
    }
}
