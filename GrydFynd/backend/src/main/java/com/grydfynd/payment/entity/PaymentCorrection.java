package com.grydfynd.payment.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.payment.enums.PaymentCorrectionType;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_corrections")
public class PaymentCorrection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_record_id", nullable = false)
    private PaymentRecord paymentRecord;

    @Enumerated(EnumType.STRING)
    @Column(name = "correction_type", nullable = false, length = 40)
    private PaymentCorrectionType correctionType;

    @Column(name = "original_recorded_paise", nullable = false)
    private int originalRecordedPaise;

    @Column(name = "correction_delta_paise", nullable = false)
    private int correctionDeltaPaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "corrected_by_user_id", nullable = false)
    private User correctedByUser;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public PaymentCorrection() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public PaymentCorrectionType getCorrectionType() { return correctionType; }
    public void setCorrectionType(PaymentCorrectionType correctionType) { this.correctionType = correctionType; }
    public int getOriginalRecordedPaise() { return originalRecordedPaise; }
    public void setOriginalRecordedPaise(int originalRecordedPaise) { this.originalRecordedPaise = originalRecordedPaise; }
    public int getCorrectionDeltaPaise() { return correctionDeltaPaise; }
    public void setCorrectionDeltaPaise(int correctionDeltaPaise) { this.correctionDeltaPaise = correctionDeltaPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public User getCorrectedByUser() { return correctedByUser; }
    public void setCorrectedByUser(User correctedByUser) { this.correctedByUser = correctedByUser; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getCreatedAt() { return createdAt; }
}
