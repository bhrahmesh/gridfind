package com.grydfynd.venue.dto;

import com.grydfynd.venue.enums.GroundType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public class UpdateGroundRequest {

    @Size(max = 100, message = "Ground name cannot exceed 100 characters")
    private String name;

    private UUID sportId;
    private String description;
    private GroundType groundType;
    private String surfaceType;

    @Min(value = 1, message = "Capacity must be at least 1")
    private Integer capacity;

    public UpdateGroundRequest() {}

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public UUID getSportId() { return sportId; }
    public void setSportId(UUID sportId) { this.sportId = sportId; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public GroundType getGroundType() { return groundType; }
    public void setGroundType(GroundType groundType) { this.groundType = groundType; }

    public String getSurfaceType() { return surfaceType; }
    public void setSurfaceType(String surfaceType) { this.surfaceType = surfaceType; }

    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }
}
