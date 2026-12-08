package com.grydfynd.booking.controller;

import com.grydfynd.booking.dto.BookingListResponse;
import com.grydfynd.booking.dto.BookingResponse;
import com.grydfynd.booking.dto.CancelBookingRequest;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.booking.service.BookingConfirmationService;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.booking.service.BookingService;
import com.grydfynd.payment.dto.CancellationPreviewRequest;
import com.grydfynd.payment.dto.CancellationPreviewResponse;
import com.grydfynd.payment.service.RefundQueryService;
import com.grydfynd.auth.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {

    private final BookingHoldService holdService;
    private final BookingConfirmationService confirmationService;
    private final BookingCancellationService cancellationService;
    private final BookingService bookingService;

    public BookingController(
            BookingHoldService holdService,
            BookingConfirmationService confirmationService,
            BookingCancellationService cancellationService,
            BookingService bookingService) {
        this.holdService = holdService;
        this.confirmationService = confirmationService;
        this.cancellationService = cancellationService;
        this.bookingService = bookingService;
    }

    /**
     * POST /api/v1/bookings/holds
     * Creates a temporary hold on a ground slot.
     * Requires header: Idempotency-Key: <uuid>
     */
    @PostMapping("/holds")
    public ResponseEntity<BookingResponse> createHold(
            @Valid @RequestBody CreateHoldRequest request,
            @RequestHeader(value = "Idempotency-Key", required = true) String idempotencyKey,
            @AuthenticationPrincipal UserPrincipal principal) {

        BookingDetails booking = holdService.createHold(request, principal.getId(), idempotencyKey);
        BookingResponse response = bookingService.toResponse(booking);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * POST /api/v1/bookings/{bookingId}/confirm
     * Confirms a held booking (dev-only).
     */
    @PostMapping("/{bookingId}/confirm")
    public ResponseEntity<BookingResponse> confirmBooking(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {

        BookingDetails booking = confirmationService.confirmBooking(bookingId, principal.getId());
        return ResponseEntity.ok(bookingService.toResponse(booking));
    }

    /**
     * POST /api/v1/bookings/{bookingId}/cancellation-preview
     * Evaluates cancellation policy snapshot, tier %, and exact refund vs cancellation charge.
     */
    @PostMapping("/{bookingId}/cancellation-preview")
    public ResponseEntity<CancellationPreviewResponse> previewCancellation(
            @PathVariable UUID bookingId,
            @RequestBody(required = false) CancellationPreviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        var calc = cancellationService.previewCustomerCancellation(
                bookingId,
                principal.getId(),
                request != null ? request.reasonCode() : null
        );
        return ResponseEntity.ok(RefundQueryService.toPreviewDto(calc));
    }

    /**
     * POST /api/v1/bookings/{bookingId}/cancel
     * Cancels a HELD, PAYMENT_PENDING, or CONFIRMED booking (including paid bookings per policy).
     */
    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancelBooking(
            @PathVariable UUID bookingId,
            @RequestBody(required = false) CancelBookingRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        String reason = (request != null) ? request.getReason() : null;
        BookingDetails booking = cancellationService.cancelBooking(
                bookingId,
                principal.getId(),
                reason,
                request != null ? request.getReasonCode() : null,
                request != null ? request.getExpectedRefundPaise() : null,
                request != null ? request.getIdempotencyKey() : null
        );
        return ResponseEntity.ok(bookingService.toResponse(booking));
    }

    /**
     * GET /api/v1/bookings/me
     * Returns the authenticated user's booking history (paginated).
     */
    @GetMapping("/me")
    public ResponseEntity<BookingListResponse> getMyBookings(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {

        BookingListResponse response = bookingService.getMyBookings(principal.getId(), page, size);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/bookings/{bookingId}
     * Returns full detail for a single booking (owner only).
     */
    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getBooking(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {

        BookingResponse response = bookingService.getBookingDetail(bookingId, principal.getId());
        return ResponseEntity.ok(response);
    }
}
