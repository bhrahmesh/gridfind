package com.grydfynd.inventory.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.MaintenanceBlockResponse;
import com.grydfynd.inventory.dto.ReleaseMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.UpdateMaintenanceBlockRequest;
import com.grydfynd.inventory.service.MaintenanceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class MaintenanceController {

    private final MaintenanceService maintenanceService;

    public MaintenanceController(MaintenanceService maintenanceService) {
        this.maintenanceService = maintenanceService;
    }

    @PostMapping("/grounds/{groundId}/maintenance-blocks")
    public ResponseEntity<MaintenanceBlockResponse> createMaintenanceBlock(
            @PathVariable UUID groundId,
            @Valid @RequestBody CreateMaintenanceBlockRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        MaintenanceBlockResponse response = maintenanceService.createMaintenanceBlock(
                principal.getId(), groundId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/grounds/{groundId}/maintenance-blocks")
    public ResponseEntity<List<MaintenanceBlockResponse>> listMaintenanceBlocks(
            @PathVariable UUID groundId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "true") boolean includeReleased,
            @AuthenticationPrincipal UserPrincipal principal) {

        Instant fromInstant = parseOptionalTimestamp(from, "from");
        Instant toInstant = parseOptionalTimestamp(to, "to");
        return ResponseEntity.ok(
                maintenanceService.listMaintenanceBlocks(
                        principal.getId(), groundId, fromInstant, toInstant, includeReleased));
    }

    @PatchMapping("/maintenance-blocks/{reservationId}")
    public ResponseEntity<MaintenanceBlockResponse> updateMaintenanceBlock(
            @PathVariable UUID reservationId,
            @Valid @RequestBody UpdateMaintenanceBlockRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        return ResponseEntity.ok(
                maintenanceService.updateMaintenanceBlock(principal.getId(), reservationId, request));
    }

    @DeleteMapping("/maintenance-blocks/{reservationId}")
    public ResponseEntity<MaintenanceBlockResponse> releaseMaintenanceBlock(
            @PathVariable UUID reservationId,
            @RequestParam(required = false) String reason,
            @RequestBody(required = false) ReleaseMaintenanceBlockRequest body,
            @AuthenticationPrincipal UserPrincipal principal) {

        String effectiveReason = (body != null && body.getReason() != null) ? body.getReason() : reason;
        return ResponseEntity.ok(
                maintenanceService.releaseMaintenanceBlock(principal.getId(), reservationId, effectiveReason));
    }

    private Instant parseOptionalTimestamp(String raw, String paramName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Invalid ISO-8601 timestamp for '" + paramName + "': " + raw);
        }
    }
}
