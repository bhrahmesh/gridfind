package com.grydfynd.payment.entity;

import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_billing_configs")
public class TenantBillingConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, unique = true)
    private Tenant tenant;

    @Column(name = "commission_bps", nullable = false)
    private int commissionBps = 300;

    @Column(name = "advance_payment_required", nullable = false)
    private boolean advancePaymentRequired = true;

    @Column(name = "advance_payment_percent", nullable = false)
    private int advancePaymentPercent = 100;

    @Column(name = "hold_duration_minutes", nullable = false)
    private int holdDurationMinutes = 10;

    @Column(name = "max_payment_pending_extension_minutes", nullable = false)
    private int maxPaymentPendingExtensionMinutes = 5;

    @Column(name = "cancel_policy_48h_pct", nullable = false)
    private int cancelPolicy48hPct = 100;

    @Column(name = "cancel_policy_24h_pct", nullable = false)
    private int cancelPolicy24hPct = 50;

    @Column(name = "cancel_policy_lt24h_pct", nullable = false)
    private int cancelPolicyLt24hPct = 0;

    @Column(name = "tax_enabled", nullable = false)
    private boolean taxEnabled = false;

    @Column(name = "receipt_prefix", nullable = false, length = 20)
    private String receiptPrefix = "RCPT";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public TenantBillingConfig() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public int getCommissionBps() { return commissionBps; }
    public void setCommissionBps(int commissionBps) { this.commissionBps = commissionBps; }
    public boolean isAdvancePaymentRequired() { return advancePaymentRequired; }
    public void setAdvancePaymentRequired(boolean advancePaymentRequired) { this.advancePaymentRequired = advancePaymentRequired; }
    public int getAdvancePaymentPercent() { return advancePaymentPercent; }
    public void setAdvancePaymentPercent(int advancePaymentPercent) { this.advancePaymentPercent = advancePaymentPercent; }
    public int getHoldDurationMinutes() { return holdDurationMinutes; }
    public void setHoldDurationMinutes(int holdDurationMinutes) { this.holdDurationMinutes = holdDurationMinutes; }
    public int getMaxPaymentPendingExtensionMinutes() { return maxPaymentPendingExtensionMinutes; }
    public void setMaxPaymentPendingExtensionMinutes(int maxPaymentPendingExtensionMinutes) { this.maxPaymentPendingExtensionMinutes = maxPaymentPendingExtensionMinutes; }
    public int getCancelPolicy48hPct() { return cancelPolicy48hPct; }
    public void setCancelPolicy48hPct(int cancelPolicy48hPct) { this.cancelPolicy48hPct = cancelPolicy48hPct; }
    public int getCancelPolicy24hPct() { return cancelPolicy24hPct; }
    public void setCancelPolicy24hPct(int cancelPolicy24hPct) { this.cancelPolicy24hPct = cancelPolicy24hPct; }
    public int getCancelPolicyLt24hPct() { return cancelPolicyLt24hPct; }
    public void setCancelPolicyLt24hPct(int cancelPolicyLt24hPct) { this.cancelPolicyLt24hPct = cancelPolicyLt24hPct; }
    public boolean isTaxEnabled() { return taxEnabled; }
    public void setTaxEnabled(boolean taxEnabled) { this.taxEnabled = taxEnabled; }
    public String getReceiptPrefix() { return receiptPrefix; }
    public void setReceiptPrefix(String receiptPrefix) { this.receiptPrefix = receiptPrefix; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
