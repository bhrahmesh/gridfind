package com.grydfynd.calendar.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class CalendarResponse {

    private UUID tenantId;
    private UUID venueId;
    private String venueName;
    private String venueTimezone;
    private String from;
    private String to;
    private Instant serverTime;
    private boolean canMutate;
    private List<CalendarGroundResponse> grounds;
    private List<CalendarOperatingWindowResponse> operatingHours;
    private List<CalendarEventResponse> events;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }

    public String getVenueTimezone() { return venueTimezone; }
    public void setVenueTimezone(String venueTimezone) { this.venueTimezone = venueTimezone; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    public Instant getServerTime() { return serverTime; }
    public void setServerTime(Instant serverTime) { this.serverTime = serverTime; }

    public boolean isCanMutate() { return canMutate; }
    public void setCanMutate(boolean canMutate) { this.canMutate = canMutate; }

    public List<CalendarGroundResponse> getGrounds() { return grounds; }
    public void setGrounds(List<CalendarGroundResponse> grounds) { this.grounds = grounds; }

    public List<CalendarOperatingWindowResponse> getOperatingHours() { return operatingHours; }
    public void setOperatingHours(List<CalendarOperatingWindowResponse> operatingHours) { this.operatingHours = operatingHours; }

    public List<CalendarEventResponse> getEvents() { return events; }
    public void setEvents(List<CalendarEventResponse> events) { this.events = events; }
}
