-- ============================================================
-- V6: Marketplace & Discovery Engine
-- PostGIS, pg_trgm, is_published, venue images, geospatial
-- ============================================================

-- Extensions
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ----------------------------------------------------------------
-- 1. Publication flag on venues
-- ----------------------------------------------------------------
ALTER TABLE venues ADD COLUMN IF NOT EXISTS is_published BOOLEAN NOT NULL DEFAULT FALSE;

-- Partial index used by discovery queries
CREATE INDEX IF NOT EXISTS idx_venues_published
    ON venues (venue_status, is_published)
    WHERE deleted_at IS NULL;

-- ----------------------------------------------------------------
-- 2. Geospatial location column (PostGIS GEOGRAPHY)
-- ----------------------------------------------------------------
ALTER TABLE venues ADD COLUMN IF NOT EXISTS location GEOGRAPHY(POINT, 4326);

-- Back-fill from existing numeric lat/lng (only where both are non-null)
UPDATE venues
SET location = ST_SetSRID(ST_MakePoint(longitude::float, latitude::float), 4326)::geography
WHERE latitude IS NOT NULL AND longitude IS NOT NULL AND location IS NULL;

-- Spatial index
CREATE INDEX IF NOT EXISTS idx_venues_location ON venues USING GIST (location);

-- ----------------------------------------------------------------
-- 3. Text search indexes using pg_trgm
-- ----------------------------------------------------------------
CREATE INDEX IF NOT EXISTS idx_venues_name_trgm    ON venues USING GIN (name gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_venues_city_trgm    ON venues USING GIN (city gin_trgm_ops);

-- ----------------------------------------------------------------
-- 4. Venue images table (cover photo + gallery)
-- ----------------------------------------------------------------
CREATE TABLE IF NOT EXISTS venue_images (
    id          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    venue_id    UUID        NOT NULL REFERENCES venues(id) ON DELETE CASCADE,
    image_url   VARCHAR(500) NOT NULL,
    alt_text    VARCHAR(255),
    is_cover    BOOLEAN     NOT NULL DEFAULT FALSE,
    sort_order  INTEGER     NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_venue_images_venue ON venue_images (venue_id, sort_order);

-- Ensure only one cover per venue
CREATE UNIQUE INDEX IF NOT EXISTS uq_venue_cover_image
    ON venue_images (venue_id)
    WHERE is_cover = TRUE;

-- ----------------------------------------------------------------
-- 5. Publish the existing test venue for development
--    (Only the specific test venue created in Phase 5 tests)
-- ----------------------------------------------------------------
UPDATE venues
SET is_published = TRUE
WHERE id = 'f6cba3c0-9b18-4741-952d-3ef80ff97b88'
  AND deleted_at IS NULL;

-- ----------------------------------------------------------------
-- 6. Sample cover image for test venue
-- ----------------------------------------------------------------
INSERT INTO venue_images (venue_id, image_url, alt_text, is_cover, sort_order)
SELECT 'f6cba3c0-9b18-4741-952d-3ef80ff97b88',
       '/images/placeholder-venue.jpg',
       'Super Arena Indiranagar',
       TRUE,
       0
WHERE EXISTS (
    SELECT 1 FROM venues WHERE id = 'f6cba3c0-9b18-4741-952d-3ef80ff97b88' AND deleted_at IS NULL
)
AND NOT EXISTS (
    SELECT 1 FROM venue_images WHERE venue_id = 'f6cba3c0-9b18-4741-952d-3ef80ff97b88' AND is_cover = TRUE
);
