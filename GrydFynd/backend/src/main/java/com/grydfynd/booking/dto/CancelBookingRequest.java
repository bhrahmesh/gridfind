package com.grydfynd.booking.dto;

import com.grydfynd.booking.enums.CancellationReasonCode;

public class CancelBookingRequest {

    private String reason;
    private CancellationReasonCode reasonCode;
    private Integer expectedRefundPaise;
    private String idempotencyKey;

    public CancelBookingRequest() {}

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public CancellationReasonCode getReasonCode() { return reasonCode; }
    public void setReasonCode(CancellationReasonCode reasonCode) { this.reasonCode = reasonCode; }

    public Integer getExpectedRefundPaise() { return expectedRefundPaise; }
    public void setExpectedRefundPaise(Integer expectedRefundPaise) { this.expectedRefundPaise = expectedRefundPaise; }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
