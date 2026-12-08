-- =============================================================
-- GrydFynd — Flyway Migration V2
-- Description : Authentication, RBAC, Multi-Tenant & Refresh Sessions
-- Author      : GrydFynd Engineering
-- Date        : 2026-11-22
-- =============================================================

-- 1. ROLES TABLE (Canonical reference for all platform & tenant roles)
CREATE TABLE roles (
    name        VARCHAR(50) PRIMARY KEY,
    description VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE roles IS 'Reference table for all 9 platform, tenant and customer roles.';

INSERT INTO roles (name, description) VALUES
    ('CUSTOMER', 'Individual player or regular booking customer'),
    ('VENUE_OWNER', 'Owner of a sports facility tenant'),
    ('VENUE_MANAGER', 'Manager of an authorized facility tenant'),
    ('GROUND_STAFF', 'Operational ground staff for check-ins and POS'),
    ('PLATFORM_ADMIN', 'Platform super-administrator with global system access'),
    ('FINANCE_MANAGER', 'Platform financial officer with billing and tax oversight'),
    ('ACADEMY_MANAGER', 'Manager of training academies hosted at facilities'),
    ('TOURNAMENT_ORGANIZER', 'Organizer of tournaments and multi-ground events'),
    ('TEAM_CAPTAIN', 'Customer leading teams and managing squad bookings');

-- 2. USERS TABLE
CREATE TABLE users (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    email               VARCHAR(255) NOT NULL,
    full_name           VARCHAR(255) NOT NULL,
    password_hash       VARCHAR(255) NOT NULL,
    phone               VARCHAR(20),
    email_verified      BOOLEAN NOT NULL DEFAULT FALSE,
    phone_verified      BOOLEAN NOT NULL DEFAULT FALSE,
    profile_photo_url   VARCHAR(500),
    language_preference VARCHAR(10) NOT NULL DEFAULT 'en',
    account_status      VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at          TIMESTAMPTZ
);

CREATE UNIQUE INDEX idx_users_email_active ON users (LOWER(email)) WHERE deleted_at IS NULL;
CREATE INDEX idx_users_phone ON users (phone) WHERE phone IS NOT NULL AND deleted_at IS NULL;

-- 3. USER GLOBAL ROLES (Platform-level roles, e.g. CUSTOMER, PLATFORM_ADMIN)
CREATE TABLE user_global_roles (
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role        VARCHAR(50) NOT NULL REFERENCES roles(name) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role)
);

CREATE INDEX idx_user_global_roles_user ON user_global_roles (user_id);

-- 4. TENANTS TABLE (Owner business accounts)
CREATE TABLE tenants (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id  UUID NOT NULL REFERENCES users(id),
    business_name  VARCHAR(255) NOT NULL,
    business_email VARCHAR(255),
    business_phone VARCHAR(20),
    city           VARCHAR(100),
    state          VARCHAR(100),
    tenant_status  VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ
);

CREATE INDEX idx_tenants_owner ON tenants (owner_user_id) WHERE deleted_at IS NULL;

-- 5. TENANT MEMBERSHIPS (Tenant-scoped access: VENUE_OWNER, VENUE_MANAGER, GROUND_STAFF)
CREATE TABLE tenant_memberships (
    id                UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id         UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role              VARCHAR(50) NOT NULL REFERENCES roles(name),
    membership_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at        TIMESTAMPTZ,
    CONSTRAINT uq_tenant_user UNIQUE (tenant_id, user_id)
);

CREATE INDEX idx_tenant_memberships_user ON tenant_memberships (user_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_tenant_memberships_tenant ON tenant_memberships (tenant_id) WHERE deleted_at IS NULL;

-- 6. REFRESH SESSIONS (Token rotation, family reuse detection, SHA-256 hashed)
CREATE TABLE refresh_sessions (
    id                     UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id                UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash             VARCHAR(64) NOT NULL UNIQUE,
    token_family           UUID NOT NULL,
    expires_at             TIMESTAMPTZ NOT NULL,
    revoked_at             TIMESTAMPTZ,
    replaced_by_token_hash VARCHAR(64),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_refresh_sessions_user ON refresh_sessions (user_id);
CREATE INDEX idx_refresh_sessions_family ON refresh_sessions (token_family);
CREATE INDEX idx_refresh_sessions_token ON refresh_sessions (token_hash);
