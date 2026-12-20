ALTER TABLE users ADD COLUMN last_interactive_at TIMESTAMP WITH TIME ZONE;
CREATE TABLE clan_inactivity_succession (
 clan_id BIGINT PRIMARY KEY REFERENCES clans(id),
 version BIGINT NOT NULL DEFAULT 0,
 owner_id BIGINT NOT NULL REFERENCES users(id),
 ownership_version BIGINT NOT NULL,
 plan_id BIGINT NOT NULL REFERENCES succession_plans(id),
 plan_revision BIGINT NOT NULL,
 candidate_id BIGINT NOT NULL REFERENCES users(id),
 inactive_days INTEGER NOT NULL CHECK (inactive_days BETWEEN 1 AND 36500),
 grace_days INTEGER NOT NULL CHECK (grace_days BETWEEN 1 AND 36500),
 configured_at TIMESTAMP WITH TIME ZONE NOT NULL,
 last_activity_at TIMESTAMP WITH TIME ZONE NOT NULL,
 warning_at TIMESTAMP WITH TIME ZONE,
 transfer_after TIMESTAMP WITH TIME ZONE,
 accepted_at TIMESTAMP WITH TIME ZONE,
 status VARCHAR(32) NOT NULL CHECK (status IN ('PENDING','ACTIVE','WAITING','DISABLED','BLOCKED','INVALIDATED','COMPLETED')),
 notice_sequence BIGINT NOT NULL DEFAULT 0,
 CHECK (owner_id <> candidate_id),
 CHECK (status <> 'WAITING' OR (warning_at IS NOT NULL AND transfer_after > warning_at AND accepted_at IS NOT NULL))
);
CREATE INDEX idx_inactivity_succession_scan ON clan_inactivity_succession(status, clan_id);
