package com.grydfynd.calendar.dto;

import java.time.Instant;
import java.util.UUID;

public class CalendarEventDetailResponse {

    private UUID reservationId;
    private UUID bookingId;
    private String bookingReference;
    private UUID tenantId;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private UUID groundId;
    private String groundName;
    private String sportName;
    private String sportCode;
    private String startTime;
    private String endTime;
    private long durationMinutes;
    private String status;
    private String reservationType;
    private String source;
    private Integer pricePaise;
    private Integer collectedPaise;
    private Integer outstandingPaise;
    private String paymentStatus;
    private String currency;
    private String expiresAt;
    private Instant confirmedAt;
    private Instant cancelledAt;
    private String cancellationReason;
    private Boolean guestCustomer;
    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private String externalPlatformName;
    private String externalBookingReference;
    private String maintenanceReason;
    private String notes;
    private Instant releasedAt;
    private String releaseReason;
    private String createdByName;
    private Instant createdAt;
    private Instant updatedAt;
    private boolean cancellable;
    private boolean editableMaintenance;
    private boolean releasableMaintenance;

    public UUID getReservationId() { return reservationId; }
    public void setReservationId(UUID reservationId) { this.reservationId = reservationId; }

    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }

    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }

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

    public String getSportCode() { return sportCode; }
    public void setSportCode(String sportCode) { this.sportCode = sportCode; }

    public String getStartTime() { return startTime; }
    public void setStartTime(String startTime) { this.startTime = startTime; }

    public String getEndTime() { return endTime; }
    public void setEndTime(String endTime) { this.endTime = endTime; }

    public long getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(long durationMinutes) { this.durationMinutes = durationMinutes; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getReservationType() { return reservationType; }
    public void setReservationType(String reservationType) { this.reservationType = reservationType; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Integer getPricePaise() { return pricePaise; }
    public void setPricePaise(Integer pricePaise) { this.pricePaise = pricePaise; }

    public Integer getCollectedPaise() { return collectedPaise; }
    public void setCollectedPaise(Integer collectedPaise) { this.collectedPaise = collectedPaise; }

    public Integer getOutstandingPaise() { return outstandingPaise; }
    public void setOutstandingPaise(Integer outstandingPaise) { this.outstandingPaise = outstandingPaise; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getExpiresAt() { return expiresAt; }
    public void setExpiresAt(String expiresAt) { this.expiresAt = expiresAt; }

    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }

    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

    public Boolean getGuestCustomer() { return guestCustomer; }
    public void setGuestCustomer(Boolean guestCustomer) { this.guestCustomer = guestCustomer; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }

    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }

    public String getExternalPlatformName() { return externalPlatformName; }
    public void setExternalPlatformName(String externalPlatformName) { this.externalPlatformName = externalPlatformName; }

    public String getExternalBookingReference() { return externalBookingReference; }
    public void setExternalBookingReference(String externalBookingReference) { this.externalBookingReference = externalBookingReference; }

    public String getMaintenanceReason() { return maintenanceReason; }
    public void setMaintenanceReason(String maintenanceReason) { this.maintenanceReason = maintenanceReason; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public Instant getReleasedAt() { return releasedAt; }
    public void setReleasedAt(Instant releasedAt) { this.releasedAt = releasedAt; }

    public String getReleaseReason() { return releaseReason; }
    public void setReleaseReason(String releaseReason) { this.releaseReason = releaseReason; }

    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public boolean isCancellable() { return cancellable; }
    public void setCancellable(boolean cancellable) { this.cancellable = cancellable; }

    public boolean isEditableMaintenance() { return editableMaintenance; }
    public void setEditableMaintenance(boolean editableMaintenance) { this.editableMaintenance = editableMaintenance; }

    public boolean isReleasableMaintenance() { return releasableMaintenance; }
    public void setReleasableMaintenance(boolean releasableMaintenance) { this.releasableMaintenance = releasableMaintenance; }
}
