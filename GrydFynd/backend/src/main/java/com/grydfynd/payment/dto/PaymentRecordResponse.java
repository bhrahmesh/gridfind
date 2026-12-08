package com.grydfynd.payment.dto;

import java.time.Instant;
import java.util.UUID;

public class PaymentRecordResponse {

    private UUID paymentId;
    private UUID bookingId;
    private int amountPaise;
    private String currency;
    private String paymentMethod;
    private String verificationType;
    private String status;
    private String externalTransactionRef;
    private String notes;
    private UUID recordedByUserId;
    private String recordedByName;
    private Instant receivedAt;
    private Instant createdAt;

    public UUID getPaymentId() { return paymentId; }
    public void setPaymentId(UUID paymentId) { this.paymentId = paymentId; }
    public UUID getBookingId() { return bookingId; }
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }
    public int getAmountPaise() { return amountPaise; }
    public void setAmountPaise(int amountPaise) { this.amountPaise = amountPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getVerificationType() { return verificationType; }
    public void setVerificationType(String verificationType) { this.verificationType = verificationType; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getExternalTransactionRef() { return externalTransactionRef; }
    public void setExternalTransactionRef(String externalTransactionRef) { this.externalTransactionRef = externalTransactionRef; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public UUID getRecordedByUserId() { return recordedByUserId; }
    public void setRecordedByUserId(UUID recordedByUserId) { this.recordedByUserId = recordedByUserId; }
    public String getRecordedByName() { return recordedByName; }
    public void setRecordedByName(String recordedByName) { this.recordedByName = recordedByName; }
    public Instant getReceivedAt() { return receivedAt; }
    public void setReceivedAt(Instant receivedAt) { this.receivedAt = receivedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
