package com.grydfynd.payment.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refund_request_groups")
public class RefundRequestGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @Column(name = "trigger_type", nullable = false, length = 40)
    private String triggerType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "policy_snapshot_id")
    private BookingCancellationPolicySnapshot policySnapshot;

    @Column(name = "booking_value_paise", nullable = false)
    private int bookingValuePaise;

    @Column(name = "valid_collected_paise", nullable = false)
    private int validCollectedPaise;

    @Column(name = "total_refund_paise", nullable = false)
    private int totalRefundPaise;

    @Column(name = "cancellation_charge_paise", nullable = false)
    private int cancellationChargePaise;

    @Column(name = "applied_refund_bps", nullable = false)
    private int appliedRefundBps;

    @Column(name = "reason_code", nullable = false, length = 50)
    private String reasonCode;

    @Column(name = "reason_text", columnDefinition = "TEXT")
    private String reasonText;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id")
    private User requestedByUser;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public RefundRequestGroup() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public String getTriggerType() { return triggerType; }
    public void setTriggerType(String triggerType) { this.triggerType = triggerType; }
    public BookingCancellationPolicySnapshot getPolicySnapshot() { return policySnapshot; }
    public void setPolicySnapshot(BookingCancellationPolicySnapshot policySnapshot) { this.policySnapshot = policySnapshot; }
    public int getBookingValuePaise() { return bookingValuePaise; }
    public void setBookingValuePaise(int bookingValuePaise) { this.bookingValuePaise = bookingValuePaise; }
    public int getValidCollectedPaise() { return validCollectedPaise; }
    public void setValidCollectedPaise(int validCollectedPaise) { this.validCollectedPaise = validCollectedPaise; }
    public int getTotalRefundPaise() { return totalRefundPaise; }
    public void setTotalRefundPaise(int totalRefundPaise) { this.totalRefundPaise = totalRefundPaise; }
    public int getCancellationChargePaise() { return cancellationChargePaise; }
    public void setCancellationChargePaise(int cancellationChargePaise) { this.cancellationChargePaise = cancellationChargePaise; }
    public int getAppliedRefundBps() { return appliedRefundBps; }
    public void setAppliedRefundBps(int appliedRefundBps) { this.appliedRefundBps = appliedRefundBps; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getReasonText() { return reasonText; }
    public void setReasonText(String reasonText) { this.reasonText = reasonText; }
    public User getRequestedByUser() { return requestedByUser; }
    public void setRequestedByUser(User requestedByUser) { this.requestedByUser = requestedByUser; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
}
