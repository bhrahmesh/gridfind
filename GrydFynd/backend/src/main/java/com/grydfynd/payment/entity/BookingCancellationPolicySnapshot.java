package com.grydfynd.payment.entity;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.payment.enums.CancellationCalculationBasis;
import com.grydfynd.payment.enums.RefundAllocationStrategy;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "booking_cancellation_policy_snapshots")
public class BookingCancellationPolicySnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false, unique = true)
    private BookingDetails booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_policy_id")
    private CancellationPolicy sourcePolicy;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion = 1;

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

    @Column(name = "price_snapshot_paise", nullable = false)
    private int priceSnapshotPaise;

    @Column(name = "policy_effective_at", nullable = false)
    private Instant policyEffectiveAt = Instant.now();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public BookingCancellationPolicySnapshot() {}

    public UUID getId() { return id; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public CancellationPolicy getSourcePolicy() { return sourcePolicy; }
    public void setSourcePolicy(CancellationPolicy sourcePolicy) { this.sourcePolicy = sourcePolicy; }
    public int getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(int policyVersion) { this.policyVersion = policyVersion; }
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
    public int getPriceSnapshotPaise() { return priceSnapshotPaise; }
    public void setPriceSnapshotPaise(int priceSnapshotPaise) { this.priceSnapshotPaise = priceSnapshotPaise; }
    public Instant getPolicyEffectiveAt() { return policyEffectiveAt; }
    public void setPolicyEffectiveAt(Instant policyEffectiveAt) { this.policyEffectiveAt = policyEffectiveAt; }
    public Instant getCreatedAt() { return createdAt; }
}
