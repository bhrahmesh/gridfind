package com.grydfynd.booking.service;

import com.grydfynd.booking.dto.BookingListResponse;
import com.grydfynd.booking.dto.BookingResponse;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrator for booking history and detail queries.
 * Maps BookingDetails → BookingResponse DTO.
 */
@Service
public class BookingService {

    private final BookingDetailsRepository bookingDetailsRepository;

    public BookingService(BookingDetailsRepository bookingDetailsRepository) {
        this.bookingDetailsRepository = bookingDetailsRepository;
    }

    @Transactional(readOnly = true)
    public BookingListResponse getMyBookings(UUID customerId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(size, 50));
        Page<BookingDetails> resultPage =
                bookingDetailsRepository.findByCustomerIdWithDetails(customerId, pageable);

        List<BookingResponse> responses = resultPage.getContent()
                .stream()
                .map(this::toResponse)
                .toList();

        return new BookingListResponse(
                responses,
                resultPage.getNumber(),
                resultPage.getSize(),
                resultPage.getTotalElements(),
                resultPage.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public BookingResponse getBookingDetail(UUID bookingId, UUID customerId) {
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(customerId)) {
            throw new SecurityException("Access denied: This booking does not belong to you.");
        }

        return toResponse(booking);
    }

    public BookingResponse toResponse(BookingDetails booking) {
        InventoryReservation res = booking.getReservation();
        BookingResponse dto = new BookingResponse();

        dto.setBookingId(booking.getId());
        dto.setBookingReference(booking.getBookingReference());
        dto.setReservationId(res.getId());
        dto.setBookingStatus(res.getReservationStatus().name());
        dto.setGroundId(res.getGround().getId());
        dto.setGroundName(res.getGround().getName());
        dto.setVenueId(res.getGround().getVenue().getId());
        dto.setVenueName(res.getGround().getVenue().getName());
        dto.setVenueTimezone(res.getGround().getVenue().getTimezone());
        dto.setStartTime(res.getStartTime());
        dto.setEndTime(res.getEndTime());
        dto.setPriceSnapshotPaise(booking.getPriceSnapshotPaise());
        dto.setPriceDisplay(formatPaise(booking.getPriceSnapshotPaise()));
        dto.setCurrency(booking.getCurrency());
        dto.setBookingSource(booking.getBookingSource().name());
        dto.setExpiresAt(res.getExpiresAt());
        dto.setPaymentDeadlineAt(res.getPaymentDeadlineAt());
        dto.setPaymentOutcome(booking.getPaymentOutcome() != null ? booking.getPaymentOutcome().name() : "NONE");
        dto.setConfirmedAt(booking.getConfirmedAt());
        dto.setCancelledAt(booking.getCancelledAt());
        dto.setCancellationReason(booking.getCancellationReason());
        dto.setCreatedAt(booking.getCreatedAt());
        dto.setServerTime(Instant.now());

        // A booking is cancellable if it is HELD, PAYMENT_PENDING, or CONFIRMED
        ReservationStatus status = res.getReservationStatus();
        dto.setCancellable(status == ReservationStatus.HELD
                || status == ReservationStatus.PAYMENT_PENDING
                || status == ReservationStatus.CONFIRMED);

        return dto;
    }

    private String formatPaise(int paise) {
        // e.g. 100000 paise → "₹1,000"
        int rupees = paise / 100;
        return "₹" + String.format("%,d", rupees);
    }
}
