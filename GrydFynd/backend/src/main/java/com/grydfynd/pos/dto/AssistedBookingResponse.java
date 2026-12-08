package com.grydfynd.pos.dto;

import com.grydfynd.payment.dto.PaymentRecordResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class AssistedBookingResponse {

    private UUID bookingId;
    private String bookingReference;
    private UUID reservationId;
    private UUID tenantId;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private UUID groundId;
    private String groundName;
    private String sportName;
    private Instant startTime;
    private Instant endTime;
    private String localStartTime;
    private String localEndTime;
    private long durationMinutes;
    private String reservationStatus;
    private String bookingSource;
    private boolean guestCustomer;
    private UUID customerId;
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private UUID createdByUserId;
    private String createdByName;
    private String notes;
    private String externalPlatformName;
    private String externalBookingReference;
    private int priceSnapshotPaise;
    private int collectedPaise;
    private int outstandingPaise;
    private String currency;
    private String paymentStatus;
    private List<PaymentRecordResponse> payments;
    private boolean cancellable;
    private boolean canRecordPayment;
    private String receiptDisclaimer;
    private Instant confirmedAt;
    private Instant cancelledAt;
    private String cancellationReason;
    private Instant createdAt;
    private Instant receiptGeneratedAt;

    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }
    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }
    public UUID getReservationId() { return reservationId; }
    public void setReservationId(UUID reservationId) { this.reservationId = reservationId; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }
    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }
    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }
    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }
    public String getGroundName() { return groundName; }
    public void setGroundName(String groundName) { this.groundName = groundName; }
    public String getSportName() { return sportName; }
    public void setSportName(String sportName) { this.sportName = sportName; }
    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }
    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }
    public String getLocalStartTime() { return localStartTime; }
    public void setLocalStartTime(String localStartTime) { this.localStartTime = localStartTime; }
    public String getLocalEndTime() { return localEndTime; }
    public void setLocalEndTime(String localEndTime) { this.localEndTime = localEndTime; }
    public long getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(long durationMinutes) { this.durationMinutes = durationMinutes; }
    public String getReservationStatus() { return reservationStatus; }
    public void setReservationStatus(String reservationStatus) { this.reservationStatus = reservationStatus; }
    public String getBookingSource() { return bookingSource; }
    public void setBookingSource(String bookingSource) { this.bookingSource = bookingSource; }
    public boolean isGuestCustomer() { return guestCustomer; }
    public void setGuestCustomer(boolean guestCustomer) { this.guestCustomer = guestCustomer; }
    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID customerId) { this.customerId = customerId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(UUID createdByUserId) { this.createdByUserId = createdByUserId; }
    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getExternalPlatformName() { return externalPlatformName; }
    public void setExternalPlatformName(String externalPlatformName) { this.externalPlatformName = externalPlatformName; }
    public String getExternalBookingReference() { return externalBookingReference; }
    public void setExternalBookingReference(String externalBookingReference) { this.externalBookingReference = externalBookingReference; }
    public int getPriceSnapshotPaise() { return priceSnapshotPaise; }
    public void setPriceSnapshotPaise(int priceSnapshotPaise) { this.priceSnapshotPaise = priceSnapshotPaise; }
    public int getCollectedPaise() { return collectedPaise; }
    public void setCollectedPaise(int collectedPaise) { this.collectedPaise = collectedPaise; }
    public int getOutstandingPaise() { return outstandingPaise; }
    public void setOutstandingPaise(int outstandingPaise) { this.outstandingPaise = outstandingPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }
    public List<PaymentRecordResponse> getPayments() { return payments; }
    public void setPayments(List<PaymentRecordResponse> payments) { this.payments = payments; }
    public boolean isCancellable() { return cancellable; }
    public void setCancellable(boolean cancellable) { this.cancellable = cancellable; }
    public boolean isCanRecordPayment() { return canRecordPayment; }
    public void setCanRecordPayment(boolean canRecordPayment) { this.canRecordPayment = canRecordPayment; }
    public String getReceiptDisclaimer() { return receiptDisclaimer; }
    public void setReceiptDisclaimer(String receiptDisclaimer) { this.receiptDisclaimer = receiptDisclaimer; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getReceiptGeneratedAt() { return receiptGeneratedAt; }
    public void setReceiptGeneratedAt(Instant receiptGeneratedAt) { this.receiptGeneratedAt = receiptGeneratedAt; }
}
