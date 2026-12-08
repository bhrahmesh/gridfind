package com.grydfynd.venue.entity;

import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.GroundType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "grounds", uniqueConstraints = {
    @UniqueConstraint(name = "uq_venue_ground_name", columnNames = {"venue_id", "name"})
})
public class Ground {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private Venue venue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sport_id", nullable = false)
    private Sport sport;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "ground_type", nullable = false, length = 50)
    private GroundType groundType = GroundType.OUTDOOR;

    @Column(name = "surface_type", length = 100)
    private String surfaceType;

    @Column(nullable = false)
    private int capacity = 10;

    @Enumerated(EnumType.STRING)
    @Column(name = "ground_status", nullable = false, length = 30)
    private GroundStatus groundStatus = GroundStatus.ACTIVE;

    @Column(name = "slot_duration_minutes", nullable = false)
    private int slotDurationMinutes = 60;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Ground() {}

    public Ground(Venue venue, Tenant tenant, Sport sport, String name,
                  String description, GroundType groundType, String surfaceType, int capacity) {
        this.venue = venue;
        this.tenant = tenant;
        this.sport = sport;
        this.name = name;
        this.description = description;
        this.groundType = groundType != null ? groundType : GroundType.OUTDOOR;
        this.surfaceType = surfaceType;
        this.capacity = capacity;
        this.groundStatus = GroundStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public Venue getVenue() { return venue; }
    public void setVenue(Venue venue) { this.venue = venue; }

    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }

    public Sport getSport() { return sport; }
    public void setSport(Sport sport) { this.sport = sport; }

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

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
