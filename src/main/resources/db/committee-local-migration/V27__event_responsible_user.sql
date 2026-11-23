-- Optional duty assignment; creator and all event/financial permissions remain unchanged.
ALTER TABLE events ADD COLUMN responsible_user_id BIGINT;
ALTER TABLE events ADD CONSTRAINT fk_events_responsible_user
    FOREIGN KEY (responsible_user_id) REFERENCES users(id);
CREATE INDEX idx_events_responsible_user ON events(responsible_user_id);
