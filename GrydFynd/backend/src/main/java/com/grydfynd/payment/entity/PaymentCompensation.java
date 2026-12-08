package com.grydfynd.payment.entity;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.payment.enums.CompensationStatus;
import com.grydfynd.payment.enums.CompensationType;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_compensations")
public class PaymentCompensation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private InventoryReservation reservation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_record_id", nullable = false, unique = true)
    private PaymentRecord paymentRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_attempt_id")
    private PaymentAttempt paymentAttempt;

    @Enumerated(EnumType.STRING)
    @Column(name = "compensation_type", nullable = false, length = 50)
    private CompensationType compensationType;

    @Column(name = "amount_paise", nullable = false)
    private int amountPaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CompensationStatus status = CompensationStatus.REQUIRED;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_id")
    private Refund refund;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_notes", columnDefinition = "TEXT")
    private String resolutionNotes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public PaymentCompensation() {}

    public UUID getId() { return id; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public InventoryReservation getReservation() { return reservation; }
    public void setReservation(InventoryReservation reservation) { this.reservation = reservation; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public PaymentAttempt getPaymentAttempt() { return paymentAttempt; }
    public void setPaymentAttempt(PaymentAttempt paymentAttempt) { this.paymentAttempt = paymentAttempt; }
    public CompensationType getCompensationType() { return compensationType; }
    public void setCompensationType(CompensationType compensationType) { this.compensationType = compensationType; }
    public int getAmountPaise() { return amountPaise; }
    public void setAmountPaise(int amountPaise) { this.amountPaise = amountPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public CompensationStatus getStatus() { return status; }
    public void setStatus(CompensationStatus status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Refund getRefund() { return refund; }
    public void setRefund(Refund refund) { this.refund = refund; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
    public String getResolutionNotes() { return resolutionNotes; }
    public void setResolutionNotes(String resolutionNotes) { this.resolutionNotes = resolutionNotes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
