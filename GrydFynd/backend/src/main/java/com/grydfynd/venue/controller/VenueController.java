package com.grydfynd.venue.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.venue.dto.*;
import com.grydfynd.venue.service.OperatingHoursService;
import com.grydfynd.venue.service.VenueService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class VenueController {

    private final VenueService venueService;
    private final OperatingHoursService operatingHoursService;

    public VenueController(VenueService venueService, OperatingHoursService operatingHoursService) {
        this.venueService = venueService;
        this.operatingHoursService = operatingHoursService;
    }

    @PostMapping("/tenants/{tenantId}/venues")
    public ResponseEntity<VenueResponse> createVenue(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateVenueRequest request) {
        VenueResponse response = venueService.createVenue(principal.getId(), tenantId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/tenants/{tenantId}/venues")
    public ResponseEntity<List<VenueResponse>> listVenuesByTenant(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID tenantId) {
        List<VenueResponse> responses = venueService.listVenuesByTenant(principal.getId(), tenantId);
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/venues/{venueId}")
    public ResponseEntity<VenueResponse> getVenue(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId) {
        VenueResponse response = venueService.getVenue(principal.getId(), venueId);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/venues/{venueId}")
    public ResponseEntity<VenueResponse> updateVenue(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId,
            @Valid @RequestBody UpdateVenueRequest request) {
        VenueResponse response = venueService.updateVenue(principal.getId(), venueId, request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/venues/{venueId}/status")
    public ResponseEntity<VenueResponse> updateVenueStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId,
            @Valid @RequestBody StatusUpdateRequest request) {
        VenueResponse response = venueService.updateVenueStatus(principal.getId(), venueId, request.getStatus());
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/venues/{venueId}/publish")
    public ResponseEntity<VenueResponse> publishVenue(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId,
            @RequestBody java.util.Map<String, Boolean> body) {
        boolean publish = Boolean.TRUE.equals(body.get("published"));
        VenueResponse response = venueService.setPublished(principal.getId(), venueId, publish);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/venues/{venueId}/operating-hours")
    public ResponseEntity<List<OperatingHoursResponse>> setOperatingHours(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId,
            @Valid @RequestBody OperatingHoursBatchRequest request) {
        List<OperatingHoursResponse> responses = operatingHoursService.setVenueOperatingHours(principal.getId(), venueId, request);
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/venues/{venueId}/operating-hours")
    public ResponseEntity<List<OperatingHoursResponse>> getOperatingHours(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID venueId) {
        List<OperatingHoursResponse> responses = operatingHoursService.getVenueOperatingHours(principal.getId(), venueId);
        return ResponseEntity.ok(responses);
    }
}
