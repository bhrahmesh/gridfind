package com.grydfynd.tenant.dto;

import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;

import java.util.UUID;

public class TenantMembershipDto {

    private UUID tenantId;
    private String businessName;
    private RoleType role;
    private MembershipStatus membershipStatus;
    private boolean canCollectOfflinePayments;

    public TenantMembershipDto() {}

    public TenantMembershipDto(UUID tenantId, String businessName, RoleType role, MembershipStatus membershipStatus) {
        this.tenantId = tenantId;
        this.businessName = businessName;
        this.role = role;
        this.membershipStatus = membershipStatus;
    }

    public TenantMembershipDto(UUID tenantId, String businessName, RoleType role,
                               MembershipStatus membershipStatus, boolean canCollectOfflinePayments) {
        this(tenantId, businessName, role, membershipStatus);
        this.canCollectOfflinePayments = canCollectOfflinePayments;
    }

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }

    public RoleType getRole() { return role; }
    public void setRole(RoleType role) { this.role = role; }

    public MembershipStatus getMembershipStatus() { return membershipStatus; }
    public void setMembershipStatus(MembershipStatus membershipStatus) { this.membershipStatus = membershipStatus; }

    public boolean isCanCollectOfflinePayments() { return canCollectOfflinePayments; }
    public void setCanCollectOfflinePayments(boolean canCollectOfflinePayments) {
        this.canCollectOfflinePayments = canCollectOfflinePayments;
    }
}
