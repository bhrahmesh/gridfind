package com.grydfynd.tenant.dto;

import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class TenantMemberResponse {

    private UUID id;
    private UUID userId;
    private String fullName;
    private String email;
    private RoleType role;
    private MembershipStatus membershipStatus;
    private boolean canCollectOfflinePayments;
    private List<UUID> assignedGroundIds;
    private Instant createdAt;

    public TenantMemberResponse() {}

    public TenantMemberResponse(UUID id, UUID userId, String fullName, String email,
                                RoleType role, MembershipStatus membershipStatus, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.fullName = fullName;
        this.email = email;
        this.role = role;
        this.membershipStatus = membershipStatus;
        this.createdAt = createdAt;
    }

    public TenantMemberResponse(UUID id, UUID userId, String fullName, String email,
                                RoleType role, MembershipStatus membershipStatus,
                                boolean canCollectOfflinePayments, List<UUID> assignedGroundIds,
                                Instant createdAt) {
        this(id, userId, fullName, email, role, membershipStatus, createdAt);
        this.canCollectOfflinePayments = canCollectOfflinePayments;
        this.assignedGroundIds = assignedGroundIds;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public RoleType getRole() { return role; }
    public void setRole(RoleType role) { this.role = role; }

    public MembershipStatus getMembershipStatus() { return membershipStatus; }
    public void setMembershipStatus(MembershipStatus membershipStatus) { this.membershipStatus = membershipStatus; }

    public boolean isCanCollectOfflinePayments() { return canCollectOfflinePayments; }
    public void setCanCollectOfflinePayments(boolean canCollectOfflinePayments) {
        this.canCollectOfflinePayments = canCollectOfflinePayments;
    }

    public List<UUID> getAssignedGroundIds() { return assignedGroundIds; }
    public void setAssignedGroundIds(List<UUID> assignedGroundIds) { this.assignedGroundIds = assignedGroundIds; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
