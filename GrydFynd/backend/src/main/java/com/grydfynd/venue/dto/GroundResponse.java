package com.grydfynd.venue.dto;

import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.GroundType;
import java.time.Instant;
import java.util.UUID;

public class GroundResponse {

    private UUID id;
    private UUID venueId;
    private String venueName;
    private UUID tenantId;
    private SportResponse sport;
    private String name;
    private String description;
    private GroundType groundType;
    private String surfaceType;
    private int capacity;
    private GroundStatus groundStatus;
    private int slotDurationMinutes;
    private int activePricingRuleCount;
    private Instant createdAt;
    private Instant updatedAt;

    public GroundResponse() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getVenueId() { return venueId; }
    public void setVenueId(UUID venueId) { this.venueId = venueId; }

    public String getVenueName() { return venueName; }
    public void setVenueName(String venueName) { this.venueName = venueName; }

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }

    public SportResponse getSport() { return sport; }
    public void setSport(SportResponse sport) { this.sport = sport; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public GroundType getGroundType() { return groundType; }
    public void setGroundType(GroundType groundType) { this.groundType = groundType; }

    public String getSurfaceType() { return surfaceType; }
    public void setSurfaceType(String surfaceType) { this.surfaceType = surfaceType; }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }

    public GroundStatus getGroundStatus() { return groundStatus; }
    public void setGroundStatus(GroundStatus groundStatus) { this.groundStatus = groundStatus; }

    public int getSlotDurationMinutes() { return slotDurationMinutes; }
    public void setSlotDurationMinutes(int slotDurationMinutes) { this.slotDurationMinutes = slotDurationMinutes; }

    public int getActivePricingRuleCount() { return activePricingRuleCount; }
    public void setActivePricingRuleCount(int activePricingRuleCount) { this.activePricingRuleCount = activePricingRuleCount; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
