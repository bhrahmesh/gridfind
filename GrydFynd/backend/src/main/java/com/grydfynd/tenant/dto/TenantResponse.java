package com.grydfynd.tenant.dto;

import com.grydfynd.auth.enums.TenantStatus;

import java.time.Instant;
import java.util.UUID;

public class TenantResponse {

    private UUID id;
    private UUID ownerUserId;
    private String businessName;
    private String businessEmail;
    private String businessPhone;
    private String city;
    private String state;
    private TenantStatus tenantStatus;
    private Instant createdAt;

    public TenantResponse() {}

    public TenantResponse(UUID id, UUID ownerUserId, String businessName, String businessEmail,
                          String businessPhone, String city, String state,
                          TenantStatus tenantStatus, Instant createdAt) {
        this.id = id;
        this.ownerUserId = ownerUserId;
        this.businessName = businessName;
        this.businessEmail = businessEmail;
        this.businessPhone = businessPhone;
        this.city = city;
        this.state = state;
        this.tenantStatus = tenantStatus;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }

    public String getBusinessEmail() { return businessEmail; }
    public void setBusinessEmail(String businessEmail) { this.businessEmail = businessEmail; }

    public String getBusinessPhone() { return businessPhone; }
    public void setBusinessPhone(String businessPhone) { this.businessPhone = businessPhone; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getState() { return state; }
    public void setState(String state) { this.state = state; }

    public TenantStatus getTenantStatus() { return tenantStatus; }
    public void setTenantStatus(TenantStatus tenantStatus) { this.tenantStatus = tenantStatus; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
