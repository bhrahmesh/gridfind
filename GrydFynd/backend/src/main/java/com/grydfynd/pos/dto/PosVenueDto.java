package com.grydfynd.pos.dto;

import java.util.List;
import java.util.UUID;

public class PosVenueDto {

    private UUID venueId;
    private String name;
    private String city;
    private String timezone;
    private String venueStatus;
    private List<PosGroundDto> grounds;

    public static class PosGroundDto {
        private UUID groundId;
        private String name;
        private String sportName;
        private String sportCode;
        private String groundType;
        private String groundStatus;
        private int slotDurationMinutes;
        private int capacity;

        public UUID getGroundId() { return groundId; }
        public void setGroundId(UUID groundId) { this.groundId = groundId; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getSportName() { return sportName; }
        public void setSportName(String sportName) { this.sportName = sportName; }
        public String getSportCode() { return sportCode; }
        public void setSportCode(String sportCode) { this.sportCode = sportCode; }
        public String getGroundType() { return groundType; }
        public void setGroundType(String groundType) { this.groundType = groundType; }
        public String getGroundStatus() { return groundStatus; }
        public void setGroundStatus(String groundStatus) { this.groundStatus = groundStatus; }
        public int getSlotDurationMinutes() { return slotDurationMinutes; }
        public void setSlotDurationMinutes(int slotDurationMinutes) { this.slotDurationMinutes = slotDurationMinutes; }
        public int getCapacity() { return capacity; }
        public void setCapacity(int capacity) { this.capacity = capacity; }
    }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public String getVenueStatus() { return venueStatus; }
    public void setVenueStatus(String venueStatus) { this.venueStatus = venueStatus; }
    public List<PosGroundDto> getGrounds() { return grounds; }
    public void setGrounds(List<PosGroundDto> grounds) { this.grounds = grounds; }
}
