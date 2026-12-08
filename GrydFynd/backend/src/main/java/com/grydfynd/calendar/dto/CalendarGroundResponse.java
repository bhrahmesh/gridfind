package com.grydfynd.calendar.dto;

import java.util.UUID;

public class CalendarGroundResponse {

    private UUID groundId;
    private String name;
    private UUID sportId;
    private String sportName;
    private String sportCode;
    private String sportIcon;
    private String groundType;
    private String groundStatus;
    private int slotDurationMinutes;
    private int capacity;

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public UUID getSportId() { return sportId; }
    public void setSportId(UUID sportId) { this.sportId = sportId; }

    public String getSportName() { return sportName; }
    public void setSportName(String sportName) { this.sportName = sportName; }

    public String getSportCode() { return sportCode; }
    public void setSportCode(String sportCode) { this.sportCode = sportCode; }

    public String getSportIcon() { return sportIcon; }
    public void setSportIcon(String sportIcon) { this.sportIcon = sportIcon; }

    public String getGroundType() { return groundType; }
    public void setGroundType(String groundType) { this.groundType = groundType; }

    public String getGroundStatus() { return groundStatus; }
    public void setGroundStatus(String groundStatus) { this.groundStatus = groundStatus; }

    public int getSlotDurationMinutes() { return slotDurationMinutes; }
    public void setSlotDurationMinutes(int slotDurationMinutes) { this.slotDurationMinutes = slotDurationMinutes; }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
}
