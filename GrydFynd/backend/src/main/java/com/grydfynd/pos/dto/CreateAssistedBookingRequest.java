package com.grydfynd.pos.dto;

import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.payment.enums.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public class CreateAssistedBookingRequest {

    @NotNull(message = "groundId is required")
    private UUID groundId;

    @NotNull(message = "startTime is required")
    private Instant startTime;

    @NotNull(message = "endTime is required")
    private Instant endTime;

    @NotNull(message = "source is required")
    private BookingSource source;

    @NotNull(message = "customer information is required")
    @Valid
    private CustomerInput customer;

    @Size(max = 500, message = "Notes must be <= 500 characters")
    private String notes;

    @Size(max = 100, message = "External platform name must be <= 100 characters")
    private String externalPlatformName;

    @Size(max = 100, message = "External booking reference must be <= 100 characters")
    private String externalBookingReference;

    private Integer expectedPricePaise;

    @Valid
    private InitialPaymentInput initialPayment;

    public static class CustomerInput {
        private UUID customerId;

        @Size(max = 120, message = "Customer name must be <= 120 characters")
        private String name;

        @Size(max = 20, message = "Customer phone must be <= 20 characters")
        private String phone;

        @Size(max = 255, message = "Customer email must be <= 255 characters")
        private String email;

        public UUID getCustomerId() { return customerId; }
        public void setCustomerId(UUID customerId) { this.customerId = customerId; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
    }

    public static class InitialPaymentInput {
        @NotNull(message = "Payment method is required")
        private PaymentMethod method;

        @NotNull(message = "Payment amount in paise is required")
        @Min(value = 1, message = "Payment amount must be positive")
        private Integer amountPaise;

        @Size(max = 100, message = "External transaction reference must be <= 100 characters")
        private String externalTransactionRef;

        @Size(max = 500, message = "Payment notes must be <= 500 characters")
        private String notes;

        public PaymentMethod getMethod() { return method; }
        public void setMethod(PaymentMethod method) { this.method = method; }
        public Integer getAmountPaise() { return amountPaise; }
        public void setAmountPaise(Integer amountPaise) { this.amountPaise = amountPaise; }
        public String getExternalTransactionRef() { return externalTransactionRef; }
        public void setExternalTransactionRef(String externalTransactionRef) { this.externalTransactionRef = externalTransactionRef; }
        public String getNotes() { return notes; }
        public void setNotes(String notes) { this.notes = notes; }
    }

    public UUID getGroundId() { return groundId; }
    public void setGroundId(UUID groundId) { this.groundId = groundId; }
    public Instant getStartTime() { return startTime; }
    public void setStartTime(Instant startTime) { this.startTime = startTime; }
    public Instant getEndTime() { return endTime; }
    public void setEndTime(Instant endTime) { this.endTime = endTime; }
    public BookingSource getSource() { return source; }
    public void setSource(BookingSource source) { this.source = source; }
    public CustomerInput getCustomer() { return customer; }
    public void setCustomer(CustomerInput customer) { this.customer = customer; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getExternalPlatformName() { return externalPlatformName; }
    public void setExternalPlatformName(String externalPlatformName) { this.externalPlatformName = externalPlatformName; }
    public String getExternalBookingReference() { return externalBookingReference; }
    public void setExternalBookingReference(String externalBookingReference) { this.externalBookingReference = externalBookingReference; }
    public Integer getExpectedPricePaise() { return expectedPricePaise; }
    public void setExpectedPricePaise(Integer expectedPricePaise) { this.expectedPricePaise = expectedPricePaise; }
    public InitialPaymentInput getInitialPayment() { return initialPayment; }
    public void setInitialPayment(InitialPaymentInput initialPayment) { this.initialPayment = initialPayment; }
}
