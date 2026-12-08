package com.grydfynd.financial.commission.entity;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.financial.commission.enums.ApplicablePaymentSources;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.commission.enums.CommissionSnapshotStatus;
import com.grydfynd.financial.commission.enums.RefundReversalPolicy;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "commission_snapshots")
public class CommissionSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_record_id", nullable = false, unique = true)
    private PaymentRecord paymentRecord;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_policy_id")
    private CommissionPolicy commissionPolicy;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion = 1;

    @Column(name = "rate_basis_points", nullable = false)
    private int rateBasisPoints;

    @Column(name = "calculation_basis", nullable = false, length = 40)
    private String calculationBasis;

    @Enumerated(EnumType.STRING)
    @Column(name = "applicable_payment_sources", nullable = false, length = 30)
    private ApplicablePaymentSources applicablePaymentSources;

    @Column(name = "eligible_amount_paise", nullable = false)
    private long eligibleAmountPaise;

    @Column(name = "commission_amount_paise", nullable = false)
    private long commissionAmountPaise;

    @Column(name = "recognized_commission_paise", nullable = false)
    private long recognizedCommissionPaise = 0;

    @Column(name = "reversed_commission_paise", nullable = false)
    private long reversedCommissionPaise = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CommissionSnapshotStatus status = CommissionSnapshotStatus.ESTIMATED;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "recognition_event", nullable = false, length = 40)
    private CommissionRecognitionEvent recognitionEvent;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_reversal_policy", nullable = false, length = 40)
    private RefundReversalPolicy refundReversalPolicy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public CommissionSnapshot() {}

    public long remainingReversibleCommissionPaise() {
        return Math.max(0L, recognizedCommissionPaise - reversedCommissionPaise);
    }

    public UUID getId() { return id; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public CommissionPolicy getCommissionPolicy() { return commissionPolicy; }
    public void setCommissionPolicy(CommissionPolicy commissionPolicy) { this.commissionPolicy = commissionPolicy; }
    public int getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(int policyVersion) { this.policyVersion = policyVersion; }
    public int getRateBasisPoints() { return rateBasisPoints; }
    public void setRateBasisPoints(int rateBasisPoints) { this.rateBasisPoints = rateBasisPoints; }
    public String getCalculationBasis() { return calculationBasis; }
    public void setCalculationBasis(String calculationBasis) { this.calculationBasis = calculationBasis; }
    public ApplicablePaymentSources getApplicablePaymentSources() { return applicablePaymentSources; }
    public void setApplicablePaymentSources(ApplicablePaymentSources applicablePaymentSources) { this.applicablePaymentSources = applicablePaymentSources; }
    public long getEligibleAmountPaise() { return eligibleAmountPaise; }
    public void setEligibleAmountPaise(long eligibleAmountPaise) { this.eligibleAmountPaise = eligibleAmountPaise; }
    public long getCommissionAmountPaise() { return commissionAmountPaise; }
    public void setCommissionAmountPaise(long commissionAmountPaise) { this.commissionAmountPaise = commissionAmountPaise; }
    public long getRecognizedCommissionPaise() { return recognizedCommissionPaise; }
    public void setRecognizedCommissionPaise(long recognizedCommissionPaise) { this.recognizedCommissionPaise = recognizedCommissionPaise; }
    public long getReversedCommissionPaise() { return reversedCommissionPaise; }
    public void setReversedCommissionPaise(long reversedCommissionPaise) { this.reversedCommissionPaise = reversedCommissionPaise; }
    public CommissionSnapshotStatus getStatus() { return status; }
    public void setStatus(CommissionSnapshotStatus status) { this.status = status; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public CommissionRecognitionEvent getRecognitionEvent() { return recognitionEvent; }
    public void setRecognitionEvent(CommissionRecognitionEvent recognitionEvent) { this.recognitionEvent = recognitionEvent; }
    public RefundReversalPolicy getRefundReversalPolicy() { return refundReversalPolicy; }
    public void setRefundReversalPolicy(RefundReversalPolicy refundReversalPolicy) { this.refundReversalPolicy = refundReversalPolicy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
