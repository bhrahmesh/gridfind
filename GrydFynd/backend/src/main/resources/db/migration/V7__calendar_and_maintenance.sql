-- ============================================================
-- V7: Unified Owner Calendar & Maintenance Management
-- ============================================================
-- Milestone 7A — Adds supplementary 1:1 maintenance metadata
-- referencing the authoritative inventory_reservations table
-- and adds a composite tenant+time index for calendar range
-- overlap queries. Does NOT store separate intervals or alter
-- booking_details.customer_id (walk-in changes stay in M8).
-- ============================================================

-- ── 1. maintenance_details (1:1 with inventory_reservations) ──
CREATE TABLE maintenance_details (
    id              UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    reservation_id  UUID         NOT NULL UNIQUE REFERENCES inventory_reservations(id),
    tenant_id       UUID         NOT NULL REFERENCES tenants(id),
    reason          VARCHAR(200) NOT NULL,
    notes           TEXT,
    created_by      UUID         NOT NULL REFERENCES users(id),
    updated_by      UUID         REFERENCES users(id),
    released_at     TIMESTAMPTZ,
    released_by     UUID         REFERENCES users(id),
    release_reason  TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_maintenance_details_tenant
    ON maintenance_details (tenant_id, created_at DESC);

-- ── 2. Composite index for tenant-scoped calendar range queries ──
CREATE INDEX idx_inv_res_tenant_time
    ON inventory_reservations (tenant_id, start_time, end_time);

COMMENT ON TABLE maintenance_details IS
    'Supplementary metadata for MAINTENANCE reservations. Time interval & blocking status remain authoritative in inventory_reservations.';
