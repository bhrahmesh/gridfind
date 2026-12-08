package com.grydfynd.financial.settlement.entity;

import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlement_batch_items")
public class SettlementBatchItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_batch_id", nullable = false)
    private SettlementBatch settlementBatch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_accrual_id", nullable = false)
    private SettlementAccrual settlementAccrual;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(name = "allocated_net_paise", nullable = false)
    private long allocatedNetPaise;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public SettlementBatchItem() {}

    public UUID getId() { return id; }
    public SettlementBatch getSettlementBatch() { return settlementBatch; }
    public void setSettlementBatch(SettlementBatch settlementBatch) { this.settlementBatch = settlementBatch; }
    public SettlementAccrual getSettlementAccrual() { return settlementAccrual; }
    public void setSettlementAccrual(SettlementAccrual settlementAccrual) { this.settlementAccrual = settlementAccrual; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public long getAllocatedNetPaise() { return allocatedNetPaise; }
    public void setAllocatedNetPaise(long allocatedNetPaise) { this.allocatedNetPaise = allocatedNetPaise; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
