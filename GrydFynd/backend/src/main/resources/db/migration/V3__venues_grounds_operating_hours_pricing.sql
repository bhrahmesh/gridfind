-- =============================================================
-- GrydFynd — Flyway Migration V3
-- Description : Venues, Grounds, Operating Hours & Pricing Rules
-- Author      : GrydFynd Engineering
-- Date        : 2026-11-22
-- =============================================================

-- 1. SPORTS CATALOG
CREATE TABLE sports (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name        VARCHAR(100) UNIQUE NOT NULL,
    code        VARCHAR(50)  UNIQUE NOT NULL,
    icon        VARCHAR(100),
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order  INTEGER NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Seed Initial Sports Catalog
INSERT INTO sports (name, code, icon, sort_order) VALUES
    ('Football', 'FOOTBALL', 'futbol', 1),
    ('Cricket', 'CRICKET', 'baseball-bat-ball', 2),
    ('Badminton', 'BADMINTON', 'feather', 3),
    ('Basketball', 'BASKETBALL', 'basketball', 4),
    ('Tennis', 'TENNIS', 'table-tennis-paddle-ball', 5),
    ('Volleyball', 'VOLLEYBALL', 'volleyball', 6),
    ('Swimming', 'SWIMMING', 'person-swimming', 7),
    ('Pickleball', 'PICKLEBALL', 'table-tennis-paddle-ball', 8),
    ('Table Tennis', 'TABLE_TENNIS', 'table-tennis-paddle-ball', 9),
    ('Squash', 'SQUASH', 'racquet', 10);

-- 2. AMENITIES CATALOG
CREATE TABLE amenities (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name        VARCHAR(100) UNIQUE NOT NULL,
    code        VARCHAR(50)  UNIQUE NOT NULL,
    icon        VARCHAR(100),
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order  INTEGER NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Seed Initial Amenities Catalog
INSERT INTO amenities (name, code, icon, sort_order) VALUES
    ('Parking', 'PARKING', 'car', 1),
    ('Floodlights', 'FLOODLIGHTS', 'lightbulb', 2),
    ('Changing Rooms', 'CHANGING_ROOMS', 'door-closed', 3),
    ('Washrooms', 'WASHROOMS', 'restroom', 4),
    ('Drinking Water', 'DRINKING_WATER', 'faucet', 5),
    ('Equipment Rental', 'EQUIPMENT_RENTAL', 'shield', 6),
    ('First Aid', 'FIRST_AID', 'kit-medical', 7),
    ('Showers', 'SHOWERS', 'shower', 8),
    ('Seating Area', 'SEATING_AREA', 'chair', 9),
    ('Cafeteria', 'CAFETERIA', 'utensils', 10),
    ('Wi-Fi', 'WIFI', 'wifi', 11),
    ('Locker Facility', 'LOCKERS', 'lock', 12);

-- 3. VENUES TABLE
CREATE TABLE venues (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id      UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    name           VARCHAR(255) NOT NULL,
    slug           VARCHAR(300) UNIQUE NOT NULL,
    description    TEXT,
    address_line1  VARCHAR(255) NOT NULL,
    address_line2  VARCHAR(255),
    city           VARCHAR(100) NOT NULL,
    state          VARCHAR(100) NOT NULL,
    postal_code    VARCHAR(20)  NOT NULL,
    latitude       DECIMAL(10, 7),
    longitude      DECIMAL(10, 7),
    contact_phone  VARCHAR(30),
    contact_email  VARCHAR(255),
    timezone       VARCHAR(50)  NOT NULL DEFAULT 'Asia/Kolkata',
    venue_status   VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ
);

CREATE INDEX idx_venues_tenant ON venues (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_venues_city   ON venues (city) WHERE deleted_at IS NULL;
CREATE INDEX idx_venues_slug   ON venues (slug) WHERE deleted_at IS NULL;

-- 4. VENUE AMENITIES (Many-to-Many join)
CREATE TABLE venue_amenities (
    venue_id   UUID NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    amenity_id UUID NOT NULL REFERENCES amenities(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (venue_id, amenity_id)
);

CREATE INDEX idx_venue_amenities_venue   ON venue_amenities (venue_id);
CREATE INDEX idx_venue_amenities_amenity ON venue_amenities (amenity_id);

-- 5. GROUNDS TABLE
CREATE TABLE grounds (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    venue_id       UUID NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    tenant_id      UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    sport_id       UUID NOT NULL REFERENCES sports(id),
    name           VARCHAR(100) NOT NULL,
    description    TEXT,
    ground_type    VARCHAR(50)  NOT NULL DEFAULT 'OUTDOOR',
    surface_type   VARCHAR(100),
    capacity       INTEGER      NOT NULL DEFAULT 10 CHECK (capacity > 0),
    ground_status  VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ,
    CONSTRAINT uq_venue_ground_name UNIQUE (venue_id, name)
);

CREATE INDEX idx_grounds_venue  ON grounds (venue_id)  WHERE deleted_at IS NULL;
CREATE INDEX idx_grounds_tenant ON grounds (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_grounds_sport  ON grounds (sport_id)  WHERE deleted_at IS NULL;

-- 6. OPERATING HOURS
CREATE TABLE operating_hours (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    venue_id    UUID NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    ground_id   UUID REFERENCES grounds(id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    open_time   TIME NOT NULL,
    close_time  TIME NOT NULL,
    is_closed   BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_operating_hours_venue  ON operating_hours (venue_id, day_of_week);
CREATE INDEX idx_operating_hours_ground ON operating_hours (ground_id, day_of_week) WHERE ground_id IS NOT NULL;

-- 7. PRICING RULES
CREATE TABLE pricing_rules (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    ground_id   UUID NOT NULL REFERENCES grounds(id) ON DELETE CASCADE,
    sport_id    UUID REFERENCES sports(id),
    rule_name   VARCHAR(100) NOT NULL,
    rule_type   VARCHAR(30)  NOT NULL DEFAULT 'REGULAR',
    day_of_week SMALLINT     CHECK (day_of_week BETWEEN 1 AND 7),
    start_time  TIME         NOT NULL,
    end_time    TIME         NOT NULL,
    price_paise INTEGER      NOT NULL CHECK (price_paise > 0),
    priority    INTEGER      NOT NULL DEFAULT 0,
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_pricing_rules_ground ON pricing_rules (ground_id) WHERE is_active = TRUE;
