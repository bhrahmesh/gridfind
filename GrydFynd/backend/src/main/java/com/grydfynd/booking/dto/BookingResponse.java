package com.grydfynd.booking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class BookingResponse {

    private UUID bookingId;
    private String bookingReference;
    private UUID reservationId;
    private String bookingStatus;       // maps to ReservationStatus
    private UUID groundId;
    private String groundName;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private Instant startTime;
    private Instant endTime;
    private int priceSnapshotPaise;
    private String priceDisplay;
    private String currency;
    private String bookingSource;
    private Instant expiresAt;          // null once confirmed/cancelled
    private Instant paymentDeadlineAt;
    private String paymentOutcome;
    private Instant confirmedAt;
    private Instant cancelledAt;
    private String cancellationReason;
    private boolean cancellable;
    private Instant createdAt;

    // Server time — helps client calculate countdown without clock skew
    private Instant serverTime;

    public BookingResponse() {}

    // ── Getters & Setters ──────────────────────────────────

    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }

    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }

    public UUID getReservationId() { return reservationId; }
    public void setReservationId(UUID reservationId) { this.reservationId = reservationId; }

    public String getBookingStatus() { return bookingStatus; }
    public void setBookingStatus(String bookingStatus) { this.bookingStatus = bookingStatus; }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }

    public String getGroundName() { return groundName; }
    public void setGroundName(String groundName) { this.groundName = groundName; }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }

    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }

    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }

    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }

    public int getPriceSnapshotPaise() { return priceSnapshotPaise; }
    public void setPriceSnapshotPaise(int priceSnapshotPaise) { this.priceSnapshotPaise = priceSnapshotPaise; }

    public String getPriceDisplay() { return priceDisplay; }
    public void setPriceDisplay(String priceDisplay) { this.priceDisplay = priceDisplay; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getBookingSource() { return bookingSource; }
    public void setBookingSource(String bookingSource) { this.bookingSource = bookingSource; }

    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    public Instant getPaymentDeadlineAt() { return paymentDeadlineAt; }
    public void setPaymentDeadlineAt(Instant paymentDeadlineAt) { this.paymentDeadlineAt = paymentDeadlineAt; }

    public String getPaymentOutcome() { return paymentOutcome; }
    public void setPaymentOutcome(String paymentOutcome) { this.paymentOutcome = paymentOutcome; }

    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }

    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

    public boolean isCancellable() { return cancellable; }
    public void setCancellable(boolean cancellable) { this.cancellable = cancellable; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getServerTime() { return serverTime; }
    public void setServerTime(Instant serverTime) { this.serverTime = serverTime; }
}
