package com.grydfynd.discovery.dto;

import java.util.UUID;

public class PublicGroundDto {

    private UUID groundId;
    private String name;
    private String sport;
    private String sportCode;
    private String sportIcon;
    private String description;
    private String groundType;
    private String surfaceType;
    private int capacity;
    private int slotDurationMinutes;
    private Integer startingPricePaise;
    private String startingPriceDisplay;

    public PublicGroundDto() {}

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSport() { return sport; }
    public void setSport(String sport) { this.sport = sport; }

    public String getSportCode() { return sportCode; }
    public void setSportCode(String sportCode) { this.sportCode = sportCode; }

    public String getSportIcon() { return sportIcon; }
    public void setSportIcon(String sportIcon) { this.sportIcon = sportIcon; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getGroundType() { return groundType; }
    public void setGroundType(String groundType) { this.groundType = groundType; }

    public String getSurfaceType() { return surfaceType; }
    public void setSurfaceType(String surfaceType) { this.surfaceType = surfaceType; }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }

    public int getSlotDurationMinutes() { return slotDurationMinutes; }
    public void setSlotDurationMinutes(int slotDurationMinutes) { this.slotDurationMinutes = slotDurationMinutes; }

    public Integer getStartingPricePaise() { return startingPricePaise; }
    public void setStartingPricePaise(Integer startingPricePaise) { this.startingPricePaise = startingPricePaise; }

    public String getStartingPriceDisplay() { return startingPriceDisplay; }
    public void setStartingPriceDisplay(String startingPriceDisplay) { this.startingPriceDisplay = startingPriceDisplay; }
}
