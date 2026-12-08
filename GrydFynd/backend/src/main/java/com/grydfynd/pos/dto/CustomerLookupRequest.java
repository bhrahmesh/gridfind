package com.grydfynd.pos.dto;

import java.util.UUID;

public class CustomerLookupRequest {

    private UUID customerId;
    private String phone;

    public UUID getCustomerId() { return customerId; }
    public void setCustomerId(UUID customerId) { this.customerId = customerId; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
}
