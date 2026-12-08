package com.grydfynd.calendar.dto;

import com.grydfynd.booking.enums.CancellationReasonCode;
import jakarta.validation.constraints.Size;

public class OwnerCancelBookingRequest {

    @Size(max = 500, message = "reason must not exceed 500 characters")
    private String reason;

    @Size(max = 1000, message = "notes must not exceed 1000 characters")
    private String notes;

    private CancellationReasonCode reasonCode;
    private Integer expectedRefundPaise;
    private String idempotencyKey;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public CancellationReasonCode getReasonCode() { return reasonCode; }
    public void setReasonCode(CancellationReasonCode reasonCode) { this.reasonCode = reasonCode; }

    public Integer getExpectedRefundPaise() { return expectedRefundPaise; }
    public void setExpectedRefundPaise(Integer expectedRefundPaise) { this.expectedRefundPaise = expectedRefundPaise; }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
