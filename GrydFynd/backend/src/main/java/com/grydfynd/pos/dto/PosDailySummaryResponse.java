package com.grydfynd.pos.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public class PosDailySummaryResponse {

    private UUID tenantId;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private LocalDate date;
    private boolean financialsVisible;

    // Reservations created on the selected venue-timezone date
    private long createdAssistedBookingsCount;
    private long createdOnlineBookingsCount;
    private long createdWalkInCount;
    private long createdPhoneCount;
    private long createdWhatsAppCount;
    private long createdOwnerCreatedCount;
    private long createdExternalCount;

    // Reservations scheduled to start on the selected venue-timezone date
    private long scheduledConfirmedCount;
    private long scheduledCancelledCount;
    private long scheduledAssistedCount;

    // Financials (nullable / null when caller is GROUND_STAFF without financial summary visibility)
    private Long scheduledConfirmedBookingValuePaise;
    private Long scheduledOutstandingBalancePaise;
    private Long paymentsReceivedTodayTotalPaise;
    private Long paymentsReceivedTodayCashPaise;
    private Long paymentsReceivedTodayUpiOfflinePaise;
    private String paymentBasisDisclaimer;

    private Instant generatedAt;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }
    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }
    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public boolean isFinancialsVisible() { return financialsVisible; }
    public void setFinancialsVisible(boolean financialsVisible) { this.financialsVisible = financialsVisible; }
    public long getCreatedAssistedBookingsCount() { return createdAssistedBookingsCount; }
    public void setCreatedAssistedBookingsCount(long createdAssistedBookingsCount) { this.createdAssistedBookingsCount = createdAssistedBookingsCount; }
    public long getCreatedOnlineBookingsCount() { return createdOnlineBookingsCount; }
    public void setCreatedOnlineBookingsCount(long createdOnlineBookingsCount) { this.createdOnlineBookingsCount = createdOnlineBookingsCount; }
    public long getCreatedWalkInCount() { return createdWalkInCount; }
    public void setCreatedWalkInCount(long createdWalkInCount) { this.createdWalkInCount = createdWalkInCount; }
    public long getCreatedPhoneCount() { return createdPhoneCount; }
    public void setCreatedPhoneCount(long createdPhoneCount) { this.createdPhoneCount = createdPhoneCount; }
    public long getCreatedWhatsAppCount() { return createdWhatsAppCount; }
    public void setCreatedWhatsAppCount(long createdWhatsAppCount) { this.createdWhatsAppCount = createdWhatsAppCount; }
    public long getCreatedOwnerCreatedCount() { return createdOwnerCreatedCount; }
    public void setCreatedOwnerCreatedCount(long createdOwnerCreatedCount) { this.createdOwnerCreatedCount = createdOwnerCreatedCount; }
    public long getCreatedExternalCount() { return createdExternalCount; }
    public void setCreatedExternalCount(long createdExternalCount) { this.createdExternalCount = createdExternalCount; }
    public long getScheduledConfirmedCount() { return scheduledConfirmedCount; }
    public void setScheduledConfirmedCount(long scheduledConfirmedCount) { this.scheduledConfirmedCount = scheduledConfirmedCount; }
    public long getScheduledCancelledCount() { return scheduledCancelledCount; }
    public void setScheduledCancelledCount(long scheduledCancelledCount) { this.scheduledCancelledCount = scheduledCancelledCount; }
    public long getScheduledAssistedCount() { return scheduledAssistedCount; }
    public void setScheduledAssistedCount(long scheduledAssistedCount) { this.scheduledAssistedCount = scheduledAssistedCount; }
    public Long getScheduledConfirmedBookingValuePaise() { return scheduledConfirmedBookingValuePaise; }
    public void setScheduledConfirmedBookingValuePaise(Long scheduledConfirmedBookingValuePaise) { this.scheduledConfirmedBookingValuePaise = scheduledConfirmedBookingValuePaise; }
    public Long getScheduledOutstandingBalancePaise() { return scheduledOutstandingBalancePaise; }
    public void setScheduledOutstandingBalancePaise(Long scheduledOutstandingBalancePaise) { this.scheduledOutstandingBalancePaise = scheduledOutstandingBalancePaise; }
    public Long getPaymentsReceivedTodayTotalPaise() { return paymentsReceivedTodayTotalPaise; }
    public void setPaymentsReceivedTodayTotalPaise(Long paymentsReceivedTodayTotalPaise) { this.paymentsReceivedTodayTotalPaise = paymentsReceivedTodayTotalPaise; }
    public Long getPaymentsReceivedTodayCashPaise() { return paymentsReceivedTodayCashPaise; }
    public void setPaymentsReceivedTodayCashPaise(Long paymentsReceivedTodayCashPaise) { this.paymentsReceivedTodayCashPaise = paymentsReceivedTodayCashPaise; }
    public Long getPaymentsReceivedTodayUpiOfflinePaise() { return paymentsReceivedTodayUpiOfflinePaise; }
    public void setPaymentsReceivedTodayUpiOfflinePaise(Long paymentsReceivedTodayUpiOfflinePaise) { this.paymentsReceivedTodayUpiOfflinePaise = paymentsReceivedTodayUpiOfflinePaise; }
    public String getPaymentBasisDisclaimer() { return paymentBasisDisclaimer; }
    public void setPaymentBasisDisclaimer(String paymentBasisDisclaimer) { this.paymentBasisDisclaimer = paymentBasisDisclaimer; }
    public Instant getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(Instant generatedAt) { this.generatedAt = generatedAt; }
}
