-- Reviewed rehearsal only: a dedicated genealogy_event01b_* PostgreSQL database.
-- Run with writers stopped and a restorable backup; never repair Flyway history.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DO $$
BEGIN
    IF NOT starts_with(current_database(), 'genealogy_event01b_') THEN
        RAISE EXCEPTION 'Dedicated Event rehearsal database required';
    END IF;
    IF to_regclass('public.events') IS NULL
            OR to_regclass('public.flyway_schema_history') IS NULL THEN
        RAISE EXCEPTION 'Expected V1 schema and Flyway history required';
    END IF;
    IF (SELECT count(*) FROM public.flyway_schema_history
            WHERE version = '1' AND success AND type = 'SQL') <> 1
            OR EXISTS (SELECT 1 FROM public.flyway_schema_history
                WHERE NOT success OR (version IS NOT NULL AND version <> '1')) THEN
        RAISE EXCEPTION 'Unexpected Flyway history; separate migration review required';
    END IF;
END $$;

LOCK TABLE public.events IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name = 'events'
                AND column_name IN ('event_type', 'status', 'version')) THEN
        RAISE EXCEPTION 'Event metadata already present; refusing partial or repeated upgrade';
    END IF;
    IF (SELECT count(*) FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name = 'events') <> 11
            OR NOT EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'events'
                    AND column_name = 'start_time'
                    AND data_type = 'timestamp without time zone' AND datetime_precision = 6)
            OR NOT EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'events'
                    AND column_name = 'end_time'
                    AND data_type = 'timestamp without time zone' AND datetime_precision = 6) THEN
        RAISE EXCEPTION 'Unexpected Event schema; separate migration review required';
    END IF;
END $$;

ALTER TABLE public.events
    ADD COLUMN event_type varchar(32) NOT NULL DEFAULT 'OTHER',
    ADD COLUMN status varchar(32) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_events_type
        CHECK (event_type IN ('MEMORIAL', 'CLAN_MEETING', 'CLAN_ACTIVITY', 'OTHER')),
    ADD CONSTRAINT ck_events_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED')),
    ADD CONSTRAINT ck_events_version CHECK (version >= 0),
    ADD CONSTRAINT ck_events_published_time CHECK (
        status = 'DRAFT' OR
        (start_time IS NOT NULL AND (end_time IS NULL OR end_time > start_time))
    );

-- No UPDATE of legacy content/time/references or writes to Flyway history.
COMMIT;
