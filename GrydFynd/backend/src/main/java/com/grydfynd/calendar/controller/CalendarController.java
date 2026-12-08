package com.grydfynd.calendar.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.calendar.dto.*;
import com.grydfynd.calendar.service.CalendarQueryService;
import com.grydfynd.calendar.service.CalendarSummaryService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/calendar")
public class CalendarController {

    private final CalendarQueryService calendarQueryService;
    private final CalendarSummaryService calendarSummaryService;
    private final BookingCancellationService cancellationService;

    public CalendarController(
            CalendarQueryService calendarQueryService,
            CalendarSummaryService calendarSummaryService,
            BookingCancellationService cancellationService) {
        this.calendarQueryService = calendarQueryService;
        this.calendarSummaryService = calendarSummaryService;
        this.cancellationService = cancellationService;
    }

    @GetMapping
    public ResponseEntity<CalendarResponse> getCalendar(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID venueId,
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false) List<UUID> groundIds,
            @RequestParam(required = false) List<UUID> sportIds,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(required = false) List<String> sources,
            @AuthenticationPrincipal UserPrincipal principal) {

        Instant fromInstant = parseTimestamp(from, "from");
        Instant toInstant = parseTimestamp(to, "to");

        return ResponseEntity.ok(
                calendarQueryService.getCalendar(
                        principal.getId(), tenantId, venueId,
                        fromInstant, toInstant,
                        groundIds, sportIds, statuses, sources));
    }

    @GetMapping("/summary")
    public ResponseEntity<CalendarSummaryResponse> getCalendarSummary(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID venueId,
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false) List<UUID> groundIds,
            @RequestParam(required = false) List<UUID> sportIds,
            @RequestParam(required = false) List<String> statuses,
            @RequestParam(required = false) List<String> sources,
            @AuthenticationPrincipal UserPrincipal principal) {

        Instant fromInstant = parseTimestamp(from, "from");
        Instant toInstant = parseTimestamp(to, "to");

        return ResponseEntity.ok(
                calendarSummaryService.getSummary(
                        principal.getId(), tenantId, venueId,
                        fromInstant, toInstant,
                        groundIds, sportIds, statuses, sources));
    }

    @GetMapping("/events/{reservationId}")
    public ResponseEntity<CalendarEventDetailResponse> getEventDetail(
            @PathVariable UUID tenantId,
            @PathVariable UUID reservationId,
            @AuthenticationPrincipal UserPrincipal principal) {

        return ResponseEntity.ok(
                calendarQueryService.getEventDetail(principal.getId(), tenantId, reservationId));
    }

    @PostMapping("/events/{reservationId}/cancellation-preview")
    public ResponseEntity<com.grydfynd.payment.dto.CancellationPreviewResponse> previewReservationCancellation(
            @PathVariable UUID tenantId,
            @PathVariable UUID reservationId,
            @RequestBody(required = false) com.grydfynd.payment.dto.CancellationPreviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var calc = cancellationService.previewTenantCancellation(
                tenantId,
                reservationId,
                principal.getId(),
                request != null ? request.reasonCode() : null
        );
        return ResponseEntity.ok(com.grydfynd.payment.service.RefundQueryService.toPreviewDto(calc));
    }

    @PostMapping("/events/{reservationId}/cancel")
    public ResponseEntity<CalendarEventDetailResponse> cancelReservation(
            @PathVariable UUID tenantId,
            @PathVariable UUID reservationId,
            @Valid @RequestBody(required = false) OwnerCancelBookingRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        String reason = request != null ? request.getReason() : null;
        String notes = request != null ? request.getNotes() : null;
        BookingDetails cancelled = cancellationService.cancelReservationByTenantActor(
                tenantId,
                reservationId,
                principal.getId(),
                reason,
                notes,
                request != null ? request.getReasonCode() : null,
                request != null ? request.getExpectedRefundPaise() : null,
                request != null ? request.getIdempotencyKey() : null
        );

        return ResponseEntity.ok(
                calendarQueryService.getEventDetail(
                        principal.getId(), tenantId, cancelled.getReservation().getId()));
    }

    private Instant parseTimestamp(String raw, String paramName) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("'" + paramName + "' timestamp is required.");
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Invalid ISO-8601 timestamp for '" + paramName + "': " + raw);
        }
    }
}
