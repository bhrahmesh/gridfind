package com.grydfynd.pos.controller;

import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.calendar.dto.OwnerCancelBookingRequest;
import com.grydfynd.pos.dto.*;
import com.grydfynd.pos.service.AssistedBookingService;
import com.grydfynd.pos.service.PosQueryService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/pos")
public class PosController {

    private final PosQueryService posQueryService;
    private final AssistedBookingService assistedBookingService;
    private final BookingCancellationService cancellationService;

    public PosController(
            PosQueryService posQueryService,
            AssistedBookingService assistedBookingService,
            BookingCancellationService cancellationService) {
        this.posQueryService = posQueryService;
        this.assistedBookingService = assistedBookingService;
        this.cancellationService = cancellationService;
    }

    @GetMapping("/venues")
    public ResponseEntity<List<PosVenueDto>> getAuthorizedVenues(
            @PathVariable UUID tenantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.getAuthorizedVenues(tenantId, principal.getId()));
    }

    @GetMapping("/availability")
    public ResponseEntity<PosAvailabilityResponse> getPosAvailability(
            @PathVariable UUID tenantId,
            @RequestParam UUID groundId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.getAvailability(tenantId, groundId, date, principal.getId()));
    }

    @PostMapping("/quote")
    public ResponseEntity<BookingPriceQuoteResponse> getQuote(
            @PathVariable UUID tenantId,
            @Valid @RequestBody BookingPriceQuoteRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(assistedBookingService.getQuote(tenantId, principal.getId(), request));
    }

    @PostMapping("/customers/lookup")
    public ResponseEntity<CustomerLookupResponse> lookupCustomer(
            @PathVariable UUID tenantId,
            @RequestBody CustomerLookupRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.lookupCustomer(tenantId, principal.getId(), request));
    }

    @PostMapping("/bookings")
    public ResponseEntity<AssistedBookingResponse> createAssistedBooking(
            @PathVariable UUID tenantId,
            @Valid @RequestBody CreateAssistedBookingRequest request,
            @RequestHeader(value = "Idempotency-Key", required = true) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {
        AssistedBookingResponse created = assistedBookingService.createAssistedBooking(
                tenantId, principal.getId(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/bookings")
    public ResponseEntity<PosBookingListResponse> listBookings(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) UUID groundId,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) String bookingReference,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.listBookings(
                tenantId, principal.getId(), venueId, groundId, source,
                fromDate, toDate, status, paymentStatus, actorUserId, bookingReference, page, size));
    }

    @GetMapping("/bookings/{bookingId}")
    public ResponseEntity<AssistedBookingResponse> getBookingDetail(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.getBookingDetail(tenantId, bookingId, principal.getId()));
    }

    @PostMapping("/bookings/{bookingId}/cancellation-preview")
    public ResponseEntity<com.grydfynd.payment.dto.CancellationPreviewResponse> previewPosCancellation(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @RequestBody(required = false) com.grydfynd.payment.dto.CancellationPreviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        AssistedBookingResponse current = posQueryService.getBookingDetail(tenantId, bookingId, principal.getId());
        var calc = cancellationService.previewTenantCancellation(
                tenantId,
                current.getReservationId(),
                principal.getId(),
                request != null ? request.reasonCode() : null
        );
        return ResponseEntity.ok(com.grydfynd.payment.service.RefundQueryService.toPreviewDto(calc));
    }

    @PostMapping("/bookings/{bookingId}/cancel")
    public ResponseEntity<AssistedBookingResponse> cancelPosBooking(
            @PathVariable UUID tenantId,
            @PathVariable UUID bookingId,
            @Valid @RequestBody(required = false) OwnerCancelBookingRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        // Look up booking -> reservationId, then delegate to shared BookingCancellationService
        AssistedBookingResponse current = posQueryService.getBookingDetail(tenantId, bookingId, principal.getId());
        String reason = request != null ? request.getReason() : null;
        String notes = request != null ? request.getNotes() : null;
        BookingDetails cancelled = cancellationService.cancelReservationByTenantActor(
                tenantId,
                current.getReservationId(),
                principal.getId(),
                reason,
                notes,
                request != null ? request.getReasonCode() : null,
                request != null ? request.getExpectedRefundPaise() : null,
                request != null ? request.getIdempotencyKey() : null
        );
        return ResponseEntity.ok(posQueryService.getBookingDetail(tenantId, cancelled.getId(), principal.getId()));
    }

    @GetMapping("/summary")
    public ResponseEntity<PosDailySummaryResponse> getDailySummary(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(posQueryService.getDailySummary(tenantId, venueId, date, principal.getId()));
    }
}
