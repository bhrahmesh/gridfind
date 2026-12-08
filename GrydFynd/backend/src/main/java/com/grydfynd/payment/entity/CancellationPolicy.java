package com.grydfynd.payment.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.payment.enums.CancellationCalculationBasis;
import com.grydfynd.payment.enums.RefundAllocationStrategy;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cancellation_policies")
public class CancellationPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, unique = true)
    private Tenant tenant;

    @Column(name = "policy_name", nullable = false, length = 100)
    private String policyName = "Default Cancellation Policy";

    @Column(nullable = false)
    private int version = 1;

    @Column(name = "tier1_min_hours", nullable = false)
    private int tier1MinHours = 48;

    @Column(name = "tier1_refund_bps", nullable = false)
    private int tier1RefundBps = 10000;

    @Column(name = "tier2_min_hours", nullable = false)
    private int tier2MinHours = 24;

    @Column(name = "tier2_refund_bps", nullable = false)
    private int tier2RefundBps = 5000;

    @Column(name = "tier3_refund_bps", nullable = false)
    private int tier3RefundBps = 0;

    @Column(name = "venue_forced_refund_bps", nullable = false)
    private int venueForcedRefundBps = 10000;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_basis", nullable = false, length = 30)
    private CancellationCalculationBasis calculationBasis = CancellationCalculationBasis.COLLECTED_PERCENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_strategy", nullable = false, length = 40)
    private RefundAllocationStrategy allocationStrategy = RefundAllocationStrategy.GATEWAY_FIRST_MOST_RECENT;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by_user_id")
    private User updatedByUser;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public CancellationPolicy() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getPolicyName() { return policyName; }
    public void setPolicyName(String policyName) { this.policyName = policyName; }
    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }
    public int getTier1MinHours() { return tier1MinHours; }
    public void setTier1MinHours(int tier1MinHours) { this.tier1MinHours = tier1MinHours; }
    public int getTier1RefundBps() { return tier1RefundBps; }
    public void setTier1RefundBps(int tier1RefundBps) { this.tier1RefundBps = tier1RefundBps; }
    public int getTier2MinHours() { return tier2MinHours; }
    public void setTier2MinHours(int tier2MinHours) { this.tier2MinHours = tier2MinHours; }
    public int getTier2RefundBps() { return tier2RefundBps; }
    public void setTier2RefundBps(int tier2RefundBps) { this.tier2RefundBps = tier2RefundBps; }
    public int getTier3RefundBps() { return tier3RefundBps; }
    public void setTier3RefundBps(int tier3RefundBps) { this.tier3RefundBps = tier3RefundBps; }
    public int getVenueForcedRefundBps() { return venueForcedRefundBps; }
    public void setVenueForcedRefundBps(int venueForcedRefundBps) { this.venueForcedRefundBps = venueForcedRefundBps; }
    public CancellationCalculationBasis getCalculationBasis() { return calculationBasis; }
    public void setCalculationBasis(CancellationCalculationBasis calculationBasis) { this.calculationBasis = calculationBasis; }
    public RefundAllocationStrategy getAllocationStrategy() { return allocationStrategy; }
    public void setAllocationStrategy(RefundAllocationStrategy allocationStrategy) { this.allocationStrategy = allocationStrategy; }
    public Instant getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(Instant effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public User getUpdatedByUser() { return updatedByUser; }
    public void setUpdatedByUser(User updatedByUser) { this.updatedByUser = updatedByUser; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
