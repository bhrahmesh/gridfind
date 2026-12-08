package com.grydfynd.auth.dto;

import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.tenant.dto.TenantMembershipDto;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class UserSummaryResponse {

    private UUID id;
    private String email;
    private String fullName;
    private String phone;
    private boolean emailVerified;
    private AccountStatus accountStatus;
    private Set<RoleType> globalRoles;
    private List<TenantMembershipDto> memberships;
    private Instant createdAt;

    public UserSummaryResponse() {}

    public UserSummaryResponse(UUID id, String email, String fullName, String phone,
                               boolean emailVerified, AccountStatus accountStatus,
                               Set<RoleType> globalRoles, List<TenantMembershipDto> memberships,
                               Instant createdAt) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.phone = phone;
        this.emailVerified = emailVerified;
        this.accountStatus = accountStatus;
        this.globalRoles = globalRoles;
        this.memberships = memberships;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }

    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus; }

    public Set<RoleType> getGlobalRoles() { return globalRoles; }
    public void setGlobalRoles(Set<RoleType> globalRoles) { this.globalRoles = globalRoles; }

    public List<TenantMembershipDto> getMemberships() { return memberships; }
    public void setMemberships(List<TenantMembershipDto> memberships) { this.memberships = memberships; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
