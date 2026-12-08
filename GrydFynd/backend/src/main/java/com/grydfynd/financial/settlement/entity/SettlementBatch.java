package com.grydfynd.financial.settlement.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.financial.settlement.enums.SettlementBatchStatus;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlement_batches")
public class SettlementBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "batch_number", nullable = false, unique = true, length = 40)
    private String batchNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "period_start", nullable = false)
    private Instant periodStart;

    @Column(name = "period_end", nullable = false)
    private Instant periodEnd;

    @Column(name = "gross_eligible_amount_paise", nullable = false)
    private long grossEligibleAmountPaise = 0;

    @Column(name = "deductions_paise", nullable = false)
    private long deductionsPaise = 0;

    @Column(name = "net_settlement_amount_paise", nullable = false)
    private long netSettlementAmountPaise = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SettlementBatchStatus status = SettlementBatchStatus.DRAFT;

    @Column(name = "review_notes", columnDefinition = "TEXT")
    private String reviewNotes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdByUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by_user_id")
    private User approvedByUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by_user_id")
    private User cancelledByUser;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public SettlementBatch() {}

    public UUID getId() { return id; }
    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Instant getPeriodStart() { return periodStart; }
    public void setPeriodStart(Instant periodStart) { this.periodStart = periodStart; }
    public Instant getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(Instant periodEnd) { this.periodEnd = periodEnd; }
    public long getGrossEligibleAmountPaise() { return grossEligibleAmountPaise; }
    public void setGrossEligibleAmountPaise(long grossEligibleAmountPaise) { this.grossEligibleAmountPaise = grossEligibleAmountPaise; }
    public long getDeductionsPaise() { return deductionsPaise; }
    public void setDeductionsPaise(long deductionsPaise) { this.deductionsPaise = deductionsPaise; }
    public long getNetSettlementAmountPaise() { return netSettlementAmountPaise; }
    public void setNetSettlementAmountPaise(long netSettlementAmountPaise) { this.netSettlementAmountPaise = netSettlementAmountPaise; }
    public SettlementBatchStatus getStatus() { return status; }
    public void setStatus(SettlementBatchStatus status) { this.status = status; }
    public String getReviewNotes() { return reviewNotes; }
    public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }
    public User getCreatedByUser() { return createdByUser; }
    public void setCreatedByUser(User createdByUser) { this.createdByUser = createdByUser; }
    public User getApprovedByUser() { return approvedByUser; }
    public void setApprovedByUser(User approvedByUser) { this.approvedByUser = approvedByUser; }
    public User getCancelledByUser() { return cancelledByUser; }
    public void setCancelledByUser(User cancelledByUser) { this.cancelledByUser = cancelledByUser; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getApprovedAt() { return approvedAt; }
    public void setApprovedAt(Instant approvedAt) { this.approvedAt = approvedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
