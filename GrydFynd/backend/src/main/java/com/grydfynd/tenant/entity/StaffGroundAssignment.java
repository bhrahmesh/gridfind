package com.grydfynd.tenant.entity;

import com.grydfynd.venue.entity.Ground;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "staff_ground_assignments", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"membership_id", "ground_id"})
})
public class StaffGroundAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", nullable = false)
    private TenantMembership membership;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ground_id", nullable = false)
    private Ground ground;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public StaffGroundAssignment() {}

    public StaffGroundAssignment(TenantMembership membership, Ground ground) {
        this.membership = membership;
        this.ground = ground;
    }

    public UUID getId() { return id; }
    public TenantMembership getMembership() { return membership; }
    public void setMembership(TenantMembership membership) { this.membership = membership; }
    public Ground getGround() { return ground; }
    public void setGround(Ground ground) { this.ground = ground; }
    public Instant getCreatedAt() { return createdAt; }
}
