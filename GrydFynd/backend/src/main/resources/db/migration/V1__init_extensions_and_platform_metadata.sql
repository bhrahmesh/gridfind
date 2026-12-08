-- =============================================================
-- GrydFynd — Flyway Migration V1
-- Description : Initial schema bootstrap
-- Author      : GrydFynd Engineering
-- Date        : 2026-11-22
-- =============================================================
-- This migration validates that:
--   1. Flyway connectivity works correctly.
--   2. The grydfynd database is reachable.
--   3. The migration pipeline is operational.
--
-- NO business tables are created here.
-- Business schema begins in V2 (Phase 2: Auth & Tenant module).
--
-- CONSTRAINT: Hibernate ddl-auto=none. Flyway owns ALL schema.
-- =============================================================

-- Enable the uuid-ossp extension for UUID generation (required from V2 onwards).
-- This is safe to run on first migration; subsequent migrations
-- do not need to re-create it.
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- Enable pgcrypto (used for secure token generation in Phase 2).
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Enable btree_gist (required for booking exclusion constraints in Phase 4).
-- Installing it now prevents migration-ordering issues later.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- =============================================================
-- Platform metadata table
-- Tracks platform-level configuration values managed by
-- the Platform Admin module (Phase 6).
-- Created here as an empty, structural placeholder with no data.
-- =============================================================
CREATE TABLE platform_metadata (
    key   VARCHAR(100) PRIMARY KEY,
    value TEXT         NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE platform_metadata IS 'Platform-wide configuration key-value store. Managed by Platform Admin.';

-- Seed a single record to confirm migration executed successfully.
INSERT INTO platform_metadata (key, value)
VALUES ('schema_version', '1'),
       ('platform_name', 'GrydFynd'),
       ('initialized_at', now()::TEXT);
