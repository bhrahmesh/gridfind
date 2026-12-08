package com.grydfynd.pos.dto;

import java.util.UUID;

public class CustomerLookupResponse {

    private boolean found;
    private CustomerSummary customer;

    public static class CustomerSummary {
        private UUID customerId;
        private String fullName;
        private String phone;

        public CustomerSummary() {}
        public CustomerSummary(UUID customerId, String fullName, String phone) {
            this.customerId = customerId;
            this.fullName = fullName;
            this.phone = phone;
        }

        public UUID getCustomerId() { return customerId; }
        public void setCustomerId(UUID customerId) { this.customerId = customerId; }
        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
    }

    public static CustomerLookupResponse notFound() {
        CustomerLookupResponse r = new CustomerLookupResponse();
        r.setFound(false);
        return r;
    }

    public static CustomerLookupResponse of(CustomerSummary customer) {
        CustomerLookupResponse r = new CustomerLookupResponse();
        r.setFound(true);
        r.setCustomer(customer);
        return r;
    }

    public boolean isFound() { return found; }
    public void setFound(boolean found) { this.found = found; }
    public CustomerSummary getCustomer() { return customer; }
    public void setCustomer(CustomerSummary customer) { this.customer = customer; }
}
