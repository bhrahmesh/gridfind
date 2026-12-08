package com.grydfynd.inventory.dto;

import jakarta.validation.constraints.Size;

public class ReleaseMaintenanceBlockRequest {

    @Size(max = 500, message = "reason must not exceed 500 characters")
    private String reason;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
