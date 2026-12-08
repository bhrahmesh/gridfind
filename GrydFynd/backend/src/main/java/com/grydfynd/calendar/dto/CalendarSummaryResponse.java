package com.grydfynd.calendar.dto;

import java.util.UUID;

public class CalendarSummaryResponse {

    private UUID tenantId;
    private UUID venueId;
    private String venueTimezone;
    private String from;
    private String to;
    private int groundCount;

    private long confirmedCount;
    private long heldCount;
    private long paymentPendingCount;
    private long maintenanceCount;
    private long cancelledCount;
    private long expiredCount;

    private long scheduledOperatingMinutes;
    private long confirmedOperatingMinutes;
    private long heldOperatingMinutes;
    private long paymentPendingOperatingMinutes;
    private long maintenanceOperatingMinutes;
    private long availableOperatingMinutes;

    private long confirmedTotalMinutes;
    private long heldTotalMinutes;
    private long maintenanceTotalMinutes;

    private double utilizationPercentage;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    public int getGroundCount() { return groundCount; }
    public void setGroundCount(int groundCount) { this.groundCount = groundCount; }

    public long getConfirmedCount() { return confirmedCount; }
    public void setConfirmedCount(long confirmedCount) { this.confirmedCount = confirmedCount; }

    public long getHeldCount() { return heldCount; }
    public void setHeldCount(long heldCount) { this.heldCount = heldCount; }

    public long getPaymentPendingCount() { return paymentPendingCount; }
    public void setPaymentPendingCount(long paymentPendingCount) { this.paymentPendingCount = paymentPendingCount; }

    public long getMaintenanceCount() { return maintenanceCount; }
    public void setMaintenanceCount(long maintenanceCount) { this.maintenanceCount = maintenanceCount; }

    public long getCancelledCount() { return cancelledCount; }
    public void setCancelledCount(long cancelledCount) { this.cancelledCount = cancelledCount; }

    public long getExpiredCount() { return expiredCount; }
    public void setExpiredCount(long expiredCount) { this.expiredCount = expiredCount; }

    public long getScheduledOperatingMinutes() { return scheduledOperatingMinutes; }
    public void setScheduledOperatingMinutes(long scheduledOperatingMinutes) { this.scheduledOperatingMinutes = scheduledOperatingMinutes; }

    public long getConfirmedOperatingMinutes() { return confirmedOperatingMinutes; }
    public void setConfirmedOperatingMinutes(long confirmedOperatingMinutes) { this.confirmedOperatingMinutes = confirmedOperatingMinutes; }

    public long getHeldOperatingMinutes() { return heldOperatingMinutes; }
    public void setHeldOperatingMinutes(long heldOperatingMinutes) { this.heldOperatingMinutes = heldOperatingMinutes; }

    public long getPaymentPendingOperatingMinutes() { return paymentPendingOperatingMinutes; }
    public void setPaymentPendingOperatingMinutes(long paymentPendingOperatingMinutes) { this.paymentPendingOperatingMinutes = paymentPendingOperatingMinutes; }

    public long getMaintenanceOperatingMinutes() { return maintenanceOperatingMinutes; }
    public void setMaintenanceOperatingMinutes(long maintenanceOperatingMinutes) { this.maintenanceOperatingMinutes = maintenanceOperatingMinutes; }

    public long getAvailableOperatingMinutes() { return availableOperatingMinutes; }
    public void setAvailableOperatingMinutes(long availableOperatingMinutes) { this.availableOperatingMinutes = availableOperatingMinutes; }

    public long getConfirmedTotalMinutes() { return confirmedTotalMinutes; }
    public void setConfirmedTotalMinutes(long confirmedTotalMinutes) { this.confirmedTotalMinutes = confirmedTotalMinutes; }

    public long getHeldTotalMinutes() { return heldTotalMinutes; }
    public void setHeldTotalMinutes(long heldTotalMinutes) { this.heldTotalMinutes = heldTotalMinutes; }

    public long getMaintenanceTotalMinutes() { return maintenanceTotalMinutes; }
    public void setMaintenanceTotalMinutes(long maintenanceTotalMinutes) { this.maintenanceTotalMinutes = maintenanceTotalMinutes; }

    public double getUtilizationPercentage() { return utilizationPercentage; }
    public void setUtilizationPercentage(double utilizationPercentage) { this.utilizationPercentage = utilizationPercentage; }
}
