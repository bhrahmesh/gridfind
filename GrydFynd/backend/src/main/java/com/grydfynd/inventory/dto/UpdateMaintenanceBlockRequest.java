package com.grydfynd.inventory.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;

public class UpdateMaintenanceBlockRequest {

    private Instant startTime;
    private Instant endTime;

    @Size(max = 200, message = "reason must not exceed 200 characters")
    private String reason;

    @Size(max = 2000, message = "notes must not exceed 2000 characters")
    private String notes;

    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }

    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
