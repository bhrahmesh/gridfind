package com.grydfynd.financial.settlement.entity;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlement_accruals")
public class SettlementAccrual {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private BookingDetails booking;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_record_id", nullable = false, unique = true)
    private PaymentRecord paymentRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ledger_transaction_id")
    private LedgerTransaction ledgerTransaction;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "gross_amount_paise", nullable = false)
    private long grossAmountPaise;

    @Column(name = "commission_deducted_paise", nullable = false)
    private long commissionDeductedPaise = 0;

    @Column(name = "refund_deducted_paise", nullable = false)
    private long refundDeductedPaise = 0;

    @Column(name = "net_accrual_paise", nullable = false)
    private long netAccrualPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "eligibility_status", nullable = false, length = 30)
    private SettlementEligibilityStatus eligibilityStatus = SettlementEligibilityStatus.PENDING_ELIGIBILITY;

    @Column(name = "eligibility_reason", columnDefinition = "TEXT")
    private String eligibilityReason;

    @Column(name = "eligible_at")
    private Instant eligibleAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public SettlementAccrual() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public LedgerTransaction getLedgerTransaction() { return ledgerTransaction; }
    public void setLedgerTransaction(LedgerTransaction ledgerTransaction) { this.ledgerTransaction = ledgerTransaction; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public long getGrossAmountPaise() { return grossAmountPaise; }
    public void setGrossAmountPaise(long grossAmountPaise) { this.grossAmountPaise = grossAmountPaise; }
    public long getCommissionDeductedPaise() { return commissionDeductedPaise; }
    public void setCommissionDeductedPaise(long commissionDeductedPaise) { this.commissionDeductedPaise = commissionDeductedPaise; }
    public long getRefundDeductedPaise() { return refundDeductedPaise; }
    public void setRefundDeductedPaise(long refundDeductedPaise) { this.refundDeductedPaise = refundDeductedPaise; }
    public long getNetAccrualPaise() { return netAccrualPaise; }
    public void setNetAccrualPaise(long netAccrualPaise) { this.netAccrualPaise = netAccrualPaise; }
    public SettlementEligibilityStatus getEligibilityStatus() { return eligibilityStatus; }
    public void setEligibilityStatus(SettlementEligibilityStatus eligibilityStatus) { this.eligibilityStatus = eligibilityStatus; }
    public String getEligibilityReason() { return eligibilityReason; }
    public void setEligibilityReason(String eligibilityReason) { this.eligibilityReason = eligibilityReason; }
    public Instant getEligibleAt() { return eligibleAt; }
    public void setEligibleAt(Instant eligibleAt) { this.eligibleAt = eligibleAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
