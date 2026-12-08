package com.grydfynd.payment.dto;

import com.grydfynd.payment.enums.PaymentMethod;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class RecordOfflinePaymentRequest {

    @NotNull(message = "Payment method is required")
    private PaymentMethod method;

    @NotNull(message = "Payment amount in paise is required")
    @Min(value = 1, message = "Payment amount must be positive")
    private Integer amountPaise;

    @Size(max = 3, message = "Currency must be a 3-letter ISO code")
    private String currency = "INR";

    @Size(max = 100, message = "External transaction reference must be <= 100 characters")
    private String externalTransactionRef;

    @Size(max = 500, message = "Notes must be <= 500 characters")
    private String notes;

    public PaymentMethod getMethod() { return method; }
    public void setMethod(PaymentMethod method) { this.method = method; }
    public Integer getAmountPaise() { return amountPaise; }
    public void setAmountPaise(Integer amountPaise) { this.amountPaise = amountPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getExternalTransactionRef() { return externalTransactionRef; }
    public void setExternalTransactionRef(String externalTransactionRef) { this.externalTransactionRef = externalTransactionRef; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
