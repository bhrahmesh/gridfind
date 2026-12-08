package com.grydfynd.payment.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.RefundReason;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "refund_reference", nullable = false, unique = true, length = 30)
    private String refundReference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_record_id", nullable = false)
    private PaymentRecord paymentRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_request_group_id")
    private RefundRequestGroup refundRequestGroup;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "compensation_id")
    private PaymentCompensation compensation;

    @Column(name = "amount_paise", nullable = false)
    private int amountPaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_method", nullable = false, length = 30)
    private PaymentMethod refundMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_type", nullable = false, length = 30)
    private PaymentVerificationType verificationType;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_status", nullable = false, length = 30)
    private RefundStatus refundStatus = RefundStatus.REQUESTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_reason", nullable = false, length = 50)
    private RefundReason refundReason;

    @Column(name = "refund_notes", columnDefinition = "TEXT")
    private String refundNotes;

    @Column(name = "gateway_provider", length = 30)
    private String gatewayProvider;

    @Column(name = "gateway_refund_id", length = 100)
    private String gatewayRefundId;

    @Column(name = "external_transaction_ref", length = 100)
    private String externalTransactionRef;

    @Column(name = "correlation_reference", length = 100)
    private String correlationReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id")
    private User requestedByUser;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "failure_code", length = 100)
    private String failureCode;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "claim_owner", length = 100)
    private String claimOwner;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Refund() {}

    public UUID getId() { return id; }
    public String getRefundReference() { return refundReference; }
    public void setRefundReference(String refundReference) { this.refundReference = refundReference; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public RefundRequestGroup getRefundRequestGroup() { return refundRequestGroup; }
    public void setRefundRequestGroup(RefundRequestGroup refundRequestGroup) { this.refundRequestGroup = refundRequestGroup; }
    public PaymentCompensation getCompensation() { return compensation; }
    public void setCompensation(PaymentCompensation compensation) { this.compensation = compensation; }
    public int getAmountPaise() { return amountPaise; }
    public void setAmountPaise(int amountPaise) { this.amountPaise = amountPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PaymentMethod getRefundMethod() { return refundMethod; }
    public void setRefundMethod(PaymentMethod refundMethod) { this.refundMethod = refundMethod; }
    public PaymentVerificationType getVerificationType() { return verificationType; }
    public void setVerificationType(PaymentVerificationType verificationType) { this.verificationType = verificationType; }
    public RefundStatus getRefundStatus() { return refundStatus; }
    public void setRefundStatus(RefundStatus refundStatus) { this.refundStatus = refundStatus; }
    public RefundReason getRefundReason() { return refundReason; }
    public void setRefundReason(RefundReason refundReason) { this.refundReason = refundReason; }
    public String getRefundNotes() { return refundNotes; }
    public void setRefundNotes(String refundNotes) { this.refundNotes = refundNotes; }
    public String getGatewayProvider() { return gatewayProvider; }
    public void setGatewayProvider(String gatewayProvider) { this.gatewayProvider = gatewayProvider; }
    public String getGatewayRefundId() { return gatewayRefundId; }
    public void setGatewayRefundId(String gatewayRefundId) { this.gatewayRefundId = gatewayRefundId; }
    public String getExternalTransactionRef() { return externalTransactionRef; }
    public void setExternalTransactionRef(String externalTransactionRef) { this.externalTransactionRef = externalTransactionRef; }
    public String getCorrelationReference() { return correlationReference; }
    public void setCorrelationReference(String correlationReference) { this.correlationReference = correlationReference; }
    public User getRequestedByUser() { return requestedByUser; }
    public void setRequestedByUser(User requestedByUser) { this.requestedByUser = requestedByUser; }
    public Instant getRequestedAt() { return requestedAt; }
    public void setRequestedAt(Instant requestedAt) { this.requestedAt = requestedAt; }
    public Instant getProcessedAt() { return processedAt; }
    public void setProcessedAt(Instant processedAt) { this.processedAt = processedAt; }
    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String failureCode) { this.failureCode = failureCode; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public int getRetryCount() { return retryCount; }
    public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
    public Instant getNextRetryAt() { return nextRetryAt; }
    public void setNextRetryAt(Instant nextRetryAt) { this.nextRetryAt = nextRetryAt; }
    public String getClaimOwner() { return claimOwner; }
    public void setClaimOwner(String claimOwner) { this.claimOwner = claimOwner; }
    public UUID getClaimToken() { return claimToken; }
    public void setClaimToken(UUID claimToken) { this.claimToken = claimToken; }
    public Instant getLeaseExpiresAt() { return leaseExpiresAt; }
    public void setLeaseExpiresAt(Instant leaseExpiresAt) { this.leaseExpiresAt = leaseExpiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
