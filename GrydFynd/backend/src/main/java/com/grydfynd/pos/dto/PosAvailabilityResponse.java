package com.grydfynd.pos.dto;

import com.grydfynd.inventory.enums.SlotStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class PosAvailabilityResponse {

    private UUID groundId;
    private String groundName;
    private UUID venueId;
    private String venueName;
    private LocalDate date;
    private String timezone;
    private int slotDurationMinutes;
    private int totalSlots;
    private int availableSlots;
    private Instant serverTime;
    private List<PosSlotDto> slots;

    public static class PosSlotDto {
        private Instant startTime;
        private Instant endTime;
        private SlotStatus status;
        private Integer pricePaise;
        private boolean walkInEligible;
        private boolean inProgressWalkIn;

        public PosSlotDto() {}
        public PosSlotDto(Instant startTime, Instant endTime, SlotStatus status, Integer pricePaise,
                          boolean walkInEligible, boolean inProgressWalkIn) {
            this.startTime = startTime;
            this.endTime = endTime;
            this.status = status;
            this.pricePaise = pricePaise;
            this.walkInEligible = walkInEligible;
            this.inProgressWalkIn = inProgressWalkIn;
        }

        public Instant getStartTime() { return startTime; }
        public void setStartTime(Instant startTime) { this.startTime = startTime; }
        public Instant getEndTime() { return endTime; }
        public void setEndTime(Instant endTime) { this.endTime = endTime; }
        public SlotStatus getStatus() { return status; }
        public void setStatus(SlotStatus status) { this.status = status; }
        public Integer getPricePaise() { return pricePaise; }
        public void setPricePaise(Integer pricePaise) { this.pricePaise = pricePaise; }
        public boolean isWalkInEligible() { return walkInEligible; }
        public void setWalkInEligible(boolean walkInEligible) { this.walkInEligible = walkInEligible; }
        public boolean isInProgressWalkIn() { return inProgressWalkIn; }
        public void setInProgressWalkIn(boolean inProgressWalkIn) { this.inProgressWalkIn = inProgressWalkIn; }
    }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }
    public String getGroundName() { return groundName; }
    public void setGroundName(String groundName) { this.groundName = groundName; }
    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }
    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public int getSlotDurationMinutes() { return slotDurationMinutes; }
    public void setSlotDurationMinutes(int slotDurationMinutes) { this.slotDurationMinutes = slotDurationMinutes; }
    public int getTotalSlots() { return totalSlots; }
    public void setTotalSlots(int totalSlots) { this.totalSlots = totalSlots; }
    public int getAvailableSlots() { return availableSlots; }
    public void setAvailableSlots(int availableSlots) { this.availableSlots = availableSlots; }
    public Instant getServerTime() { return serverTime; }
    public void setServerTime(Instant serverTime) { this.serverTime = serverTime; }
    public List<PosSlotDto> getSlots() { return slots; }
    public void setSlots(List<PosSlotDto> slots) { this.slots = slots; }
}
