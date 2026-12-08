package com.grydfynd.venue.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import java.util.UUID;

public class OperatingHoursResponse {

    private UUID id;
    private UUID venueId;
    private UUID groundId;
    private short dayOfWeek;
    private String dayName;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime openTime;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime closeTime;

    private boolean closed;

    public OperatingHoursResponse() {}

    public OperatingHoursResponse(UUID id, UUID venueId, UUID groundId, short dayOfWeek,
                                  String dayName, LocalTime openTime, LocalTime closeTime, boolean closed) {
        this.id = id;
        this.venueId = venueId;
        this.groundId = groundId;
        this.dayOfWeek = dayOfWeek;
        this.dayName = dayName;
        this.openTime = openTime;
        this.closeTime = closeTime;
        this.closed = closed;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }

    public short getDayOfWeek() { return dayOfWeek; }
    public void setDayOfWeek(short dayOfWeek) { this.dayOfWeek = dayOfWeek; }

    public String getDayName() { return dayName; }
    public void setDayName(String dayName) { this.dayName = dayName; }

    public LocalTime getOpenTime() { return openTime; }
    public void setOpenTime(LocalTime openTime) { this.openTime = openTime; }

    public LocalTime getCloseTime() { return closeTime; }
    public void setCloseTime(LocalTime closeTime) { this.closeTime = closeTime; }

    public boolean isClosed() { return closed; }
    public void setClosed(boolean closed) { this.closed = closed; }
}
