-- Task 12A: one-time manual upgrade of CURRENT PG16 development DB (Flyway disabled).
-- Execute ONLY AFTER backup and reviewing the current schema/data. No DROP/DELETE.
-- psql -v ON_ERROR_STOP=1 -U vl_test -d vietlineage_test -f <file>
-- Run BEFORE rebooting the Spring application with modified Location.java.
BEGIN;

ALTER TABLE locations
    ADD COLUMN IF NOT EXISTS location_type VARCHAR(32);
ALTER TABLE locations
    ADD COLUMN IF NOT EXISTS visibility VARCHAR(16);

-- Conservative defaults for old records; do not disclose legacy cemetery data.
UPDATE locations
SET location_type = 'OTHER'
WHERE location_type IS NULL OR BTRIM(location_type) = '';

UPDATE locations
SET visibility = 'MEMBERS_ONLY'
WHERE visibility IS NULL OR BTRIM(visibility) = '';

-- If preexisting nonstandard values exist, review them before running new JPA mapping.
ALTER TABLE locations
    ALTER COLUMN location_type SET DEFAULT 'OTHER',
    ALTER COLUMN location_type SET NOT NULL,
    ALTER COLUMN visibility SET DEFAULT 'MEMBERS_ONLY',
    ALTER COLUMN visibility SET NOT NULL;

CREATE INDEX IF NOT EXISTS idx_locations_clan_type
    ON locations (clan_id, location_type);

COMMIT;

-- Verification (read-only):
-- SELECT column_name, data_type, is_nullable, column_default
-- FROM information_schema.columns
-- WHERE table_schema = 'public' AND table_name = 'locations'
--   AND column_name IN ('location_type', 'visibility') ORDER BY column_name;
-- SELECT location_type, visibility, COUNT(*) FROM locations GROUP BY 1, 2;
