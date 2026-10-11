-- Synthetic fixture only, after V1 on a new dedicated Event rehearsal database.
INSERT INTO clans(id, name, code, created_at, updated_at)
VALUES (9000001, 'Fixture', 'EVENT_LEGACY_FIXTURE', now(), now());
INSERT INTO users(id, email, password_hash, status, created_at, updated_at)
VALUES (9000001, 'event-fixture@example.invalid', 'unused-fixture', 'ACTIVE', now(), now());
INSERT INTO family_trees(id, name, clan_id, created_at, updated_at)
VALUES (9000001, 'Fixture', 9000001, now(), now());
INSERT INTO family_members(id, full_name, family_tree_id, created_at, updated_at)
VALUES (9000001, 'Fixture', 9000001, now(), now());
INSERT INTO locations(id, name, clan_id, location_type, visibility, created_at, updated_at)
VALUES (9000001, 'Fixture', 9000001, 'OTHER', 'PRIVATE', now(), now());
INSERT INTO media_assets(id, created_at, updated_at)
VALUES (9000001, now(), now());
INSERT INTO events(id, name, description, clan_id, organizer_id, related_member_id, location_id,
        start_time, end_time, created_at, updated_at)
VALUES (9000001, 'Legacy fixture', 'Legacy fixture description', 9000001, 9000001, 9000001, 9000001,
        '1900-01-01 09:00:00.123456', '1900-01-01 10:00:00.123456', now(), now()),
       (9000002, 'Legacy invalid date fixture', NULL, 9000001, NULL, NULL, NULL,
        '1900-01-01 09:00:00', '1900-01-01 08:00:00', now(), now()),
       (9000003, 'Legacy undated fixture', NULL, 9000001, NULL, NULL, NULL,
        NULL, NULL, now(), now());
INSERT INTO event_media(event_id, media_asset_id) VALUES (9000001, 9000001);
INSERT INTO notification_rules(id, event_id, enabled, channel, created_at, updated_at)
VALUES (9000001, 9000001, false, 'IN_APP', now(), now());
INSERT INTO donations(id, event_id, clan_id, donor_id, amount, status, created_at, updated_at)
VALUES (9000001, 9000001, 9000001, 9000001, 1, 'FAILED', now(), now());
