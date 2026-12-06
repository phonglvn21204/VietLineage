\set ON_ERROR_STOP on
\getenv demo_password DEMO_PASSWORD
SELECT current_database() = 'vietlineage_local' AS local_database \gset
\if :local_database
\else
  DO $$ BEGIN RAISE EXCEPTION 'Refusing to seed a database other than vietlineage_local.'; END $$;
\endif

BEGIN;
SELECT pg_advisory_xact_lock(20261004, 900000);
CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS unaccent;

-- Fixed demo IDs in an isolated local database; preserve edits on subsequent runs.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM clans WHERE id = 900001 AND code <> 'VL-DEMO') THEN
    RAISE EXCEPTION 'Reserved demo clan ID is already in use';
  END IF;
END $$;

-- Experimental catalog only for the local VNPay sandbox. This is not a commercial price list.
INSERT INTO subscriptions (created_at, updated_at, code, name, description,
                           price, currency, duration_days, version, sale_enabled)
VALUES (now(), now(), 'SANDBOX_30D', 'Sandbox 30 ngày',
        'Gói thử nghiệm backend; không dùng làm giá bán thực tế.', 12000.00, 'VND', 30, 0, true)
ON CONFLICT (code) DO NOTHING;

INSERT INTO subscription_properties (created_at, updated_at, subscription_id, property_key, property_value)
SELECT now(), now(), s.id, v.property_key, v.property_value
FROM subscriptions s
CROSS JOIN (VALUES ('MAX_TREES', '200'), ('MAX_MEMBERS', '200000')) AS v(property_key, property_value)
WHERE s.code = 'SANDBOX_30D'
ON CONFLICT (subscription_id, property_key) DO NOTHING;

-- Local-only platform policy; preserve changes already made by an administrator.
INSERT INTO subscription_settings (
    id, version, created_at, updated_at,
    free_max_trees, free_max_members,
    new_orders_enabled, renewals_enabled,
    checkout_ttl_minutes, retro_requests_enabled)
VALUES (1, 0, now(), now(), 100, 100000, true, true, 15, true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO users (id, created_at, updated_at, email, full_name, password_hash,
                   email_verified, phone_verified, status)
VALUES
  (900001, now(), now(), 'owner@vietlineage.test', 'Chủ cây Demo', crypt(:'demo_password', gen_salt('bf', 10)), true, false, 'ACTIVE'),
  (900002, now(), now(), 'reader@vietlineage.test', 'Người xem Demo', crypt(:'demo_password', gen_salt('bf', 10)), true, false, 'ACTIVE'),
  (900003, now(), now(), 'outsider@vietlineage.test', 'Người ngoài Demo', crypt(:'demo_password', gen_salt('bf', 10)), true, false, 'ACTIVE')
ON CONFLICT (id) DO NOTHING;

INSERT INTO clans (id, created_at, updated_at, code, name, description, owner_id)
VALUES (900001, now(), now(), 'VL-DEMO', 'Họ Trần — dữ liệu giả lập',
        'Gia đình hoàn toàn hư cấu để kiểm thử local.', 900001)
ON CONFLICT (id) DO NOTHING;


-- One restoration credit for the local demo only. A trial fixture has no payment.
WITH demo_restoration_trial AS (
    INSERT INTO subscription_orders (
        created_at, updated_at, amount, currency, order_code, status,
        buyer_id, subscription_id, clan_id, plan_version, plan_code_snapshot,
        plan_name_snapshot, duration_days_snapshot, max_trees_snapshot,
        max_members_snapshot, max_retro_restorations_snapshot
    )
    SELECT now(), now(), 0, 'VND', 'LOCAL-DEMO-RESTORATION-TRIAL', 'TRIAL',
           c.owner_id, s.id, c.id, s.version, s.code, 'Local restoration trial',
           30, 200, 200000, 1
    FROM clans c
    JOIN subscriptions s ON s.code = 'SANDBOX_30D'
    JOIN users u ON u.id = c.owner_id AND u.email = 'owner@vietlineage.test'
    WHERE c.id = 900001 AND c.code = 'VL-DEMO'
      AND NOT EXISTS (
          SELECT 1 FROM clan_subscription_periods p
          WHERE p.clan_id = c.id AND p.ends_at > now()
      )
    ON CONFLICT (order_code) DO NOTHING
    RETURNING id, clan_id
)
INSERT INTO clan_subscription_periods (
    created_at, updated_at, clan_id, order_id, starts_at, ends_at
)
SELECT now(), now(), clan_id, id, now(), now() + interval '30 days'
FROM demo_restoration_trial;

INSERT INTO clan_roles (id, created_at, updated_at, clan_id, code, name)
VALUES (900001, now(), now(), 900001, 'CLAN_ADMINISTRATOR', 'Clan Administrator'),
       (900002, now(), now(), 900001, 'CLAN_MEMBER', 'Clan Member')
ON CONFLICT (id) DO NOTHING;

INSERT INTO clan_memberships (id, created_at, updated_at, joined_at, status, clan_id, role_id, user_id)
VALUES (900001, now(), now(), now(), 'ACTIVE', 900001, 900001, 900001),
       (900002, now(), now(), now(), 'ACTIVE', 900001, 900002, 900002)
ON CONFLICT (id) DO NOTHING;

INSERT INTO family_trees (id, created_at, updated_at, clan_id, name, description,
                         kinship_policy, kinship_vocabulary, kinship_junior_address)
VALUES
  (900001, now(), now(), 900001, 'Demo Bắc', 'Cùng gia đình giả lập; bộ từ NORTHERN/CHAU.', 'PARENT_ORDER', 'NORTHERN', 'CHAU'),
  (900002, now(), now(), 900001, 'Demo Trung', 'Cùng gia đình giả lập; bộ từ CENTRAL/CHAU.', 'PARENT_ORDER', 'CENTRAL', 'CHAU'),
  (900003, now(), now(), 900001, 'Demo Nam', 'Cùng gia đình giả lập; bộ từ SOUTHERN/CON.', 'PARENT_ORDER', 'SOUTHERN', 'CON')
ON CONFLICT (id) DO NOTHING;

WITH people (n, full_name, gender, birth_year) AS (VALUES
  (1, 'Trần Văn Đức', 'MALE', 1950),
  (2, 'Lê Thị Mai', 'FEMALE', 1952),
  (3, 'Trần Văn Bình', 'MALE', 1973),
  (4, 'Nguyễn Thị Lan', 'FEMALE', 1975),
  (5, 'Trần Văn Hùng', 'MALE', 1968),
  (6, 'Trần Thị Hoa', 'FEMALE', 1978),
  (7, 'Trần Văn Nam', 'MALE', 1980),
  (8, 'Phạm Thị Thu', 'FEMALE', 1970),
  (9, 'Lê Thị Hạnh', 'FEMALE', 1982),
  (10, 'Đỗ Văn Tuấn', 'MALE', 1976),
  (11, 'Nguyễn Văn Phúc', 'MALE', 1948),
  (12, 'Vũ Thị Hương', 'FEMALE', 1951),
  (13, 'Nguyễn Văn Thành', 'MALE', 1970),
  (14, 'Nguyễn Thị Hồng', 'FEMALE', 1972),
  (15, 'Nguyễn Văn Hải', 'MALE', 1979),
  (16, 'Nguyễn Thị Ngọc', 'FEMALE', 1983),
  (17, 'Phan Thị Yến', 'FEMALE', 1974),
  (18, 'Bùi Văn Sơn', 'MALE', 1971),
  (19, 'Trần Minh An', 'MALE', 2000),
  (20, 'Trần Minh Anh', 'FEMALE', 2004),
  (21, 'Trần Quốc Bảo', 'MALE', 1998),
  (22, 'Trần Khánh Vy', 'FEMALE', 2003),
  (23, 'Trần Hoài Linh', 'UNKNOWN', NULL),
  (24, 'Người chưa rõ tên', 'UNKNOWN', NULL),
  (25, 'Trần Văn Cường', 'MALE', 1960),
  (26, 'Trần Thanh Long', 'MALE', 2002),
  (27, 'Ngô Thị Liên', 'FEMALE', 1977),
  (28, 'Trần Minh Khang', 'MALE', 2000)
)
INSERT INTO family_members (
  id, created_at, updated_at, family_tree_id, full_name, gender, birth_year,
  birth_calendar, birth_precision, birth_qualifier, birth_month, birth_day, date_of_birth,
  life_status, visibility, archived, archived_at, unknown_name, hometown,
  normalized_name, folded_name, normalized_hometown, biography,
  death_year, death_calendar, death_precision, death_qualifier,
  anniversary_calendar, anniversary_month, anniversary_day, anniversary_precision, anniversary_qualifier)
SELECT
  900000 + t * 1000 + n, now(), now(), 900000 + t, full_name, gender, birth_year,
  CASE WHEN birth_year IS NOT NULL THEN 'SOLAR' END,
  CASE WHEN birth_year IS NOT NULL THEN CASE WHEN n IN (19,28) THEN 'DAY' ELSE 'YEAR' END END,
  CASE WHEN birth_year IS NOT NULL THEN 'EXACT' END,
  CASE WHEN n IN (19,28) THEN 6 END, CASE WHEN n IN (19,28) THEN 1 END,
  CASE WHEN n IN (19,28) THEN DATE '2000-06-01' END,
  CASE WHEN n IN (1,11) THEN 'DECEASED' WHEN n = 23 THEN 'MISSING' WHEN n = 24 THEN 'UNKNOWN' ELSE 'ALIVE' END,
  CASE WHEN n = 24 THEN 'RESTRICTED' ELSE 'MEMBERS_ONLY' END,
  n = 25, CASE WHEN n = 25 THEN now() END, n = 24, 'Đà Nẵng',
  lower(unaccent(full_name)), lower(full_name), 'da nang',
  'Dữ liệu hoàn toàn hư cấu; không dùng làm chứng cứ gia phả.',
  CASE WHEN n IN (1,11) THEN 2020 END,
  CASE WHEN n IN (1,11) THEN 'SOLAR' END,
  CASE WHEN n IN (1,11) THEN 'YEAR' END,
  CASE WHEN n IN (1,11) THEN 'EXACT' END,
  CASE WHEN n = 1 THEN 'LUNAR' END,
  CASE WHEN n = 1 THEN 8 END, CASE WHEN n = 1 THEN 15 END,
  CASE WHEN n = 1 THEN 'DAY' END, CASE WHEN n = 1 THEN 'EXACT' END
FROM people CROSS JOIN generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

WITH parents (n, parent_n, child_n, role, kind) AS (VALUES
  (1,1,3,'FATHER','BIOLOGICAL'), (2,2,3,'MOTHER','BIOLOGICAL'),
  (3,1,5,'FATHER','BIOLOGICAL'), (4,2,5,'MOTHER','BIOLOGICAL'),
  (5,1,6,'FATHER','BIOLOGICAL'), (6,2,6,'MOTHER','BIOLOGICAL'),
  (7,1,7,'FATHER','BIOLOGICAL'), (8,2,7,'MOTHER','BIOLOGICAL'),
  (9,11,4,'FATHER','BIOLOGICAL'), (10,12,4,'MOTHER','BIOLOGICAL'),
  (11,11,13,'FATHER','BIOLOGICAL'), (12,12,13,'MOTHER','BIOLOGICAL'),
  (13,11,14,'FATHER','BIOLOGICAL'), (14,12,14,'MOTHER','BIOLOGICAL'),
  (15,11,15,'FATHER','BIOLOGICAL'), (16,12,15,'MOTHER','BIOLOGICAL'),
  (17,11,16,'FATHER','BIOLOGICAL'), (18,12,16,'MOTHER','BIOLOGICAL'),
  (19,3,19,'FATHER','BIOLOGICAL'), (20,4,19,'MOTHER','BIOLOGICAL'),
  (21,3,20,'FATHER','BIOLOGICAL'), (22,4,20,'MOTHER','BIOLOGICAL'),
  (23,5,21,'FATHER','BIOLOGICAL'), (24,8,21,'MOTHER','BIOLOGICAL'),
  (25,3,22,'FATHER','ADOPTIVE'), (26,4,22,'MOTHER','ADOPTIVE'),
  (27,3,23,'FATHER','BIOLOGICAL'), (28,4,23,'MOTHER','BIOLOGICAL'),
  (29,3,24,'FATHER','BIOLOGICAL'), (30,4,24,'MOTHER','BIOLOGICAL'),
  (31,3,26,'FATHER','BIOLOGICAL'), (32,27,26,'MOTHER','BIOLOGICAL'),
  (33,3,28,'FATHER','BIOLOGICAL'), (34,4,28,'MOTHER','BIOLOGICAL')
)
INSERT INTO family_relationships (id, created_at, updated_at, family_tree_id,
  from_member_id, to_member_id, relationship_type, parent_role, parentage_kind,
  episode, canonical_key, status, visibility, source_note)
SELECT 900000 + t * 1000 + n, now(), now(), 900000 + t,
  900000 + t * 1000 + parent_n, 900000 + t * 1000 + child_n,
  'PARENT_CHILD', role, kind, CASE WHEN kind = 'ADOPTIVE' THEN 'demo-adoption' END,
  'PARENT_CHILD:' || (900000 + t * 1000 + parent_n) || ':' || (900000 + t * 1000 + child_n) || ':' || kind
    || CASE WHEN kind = 'ADOPTIVE' THEN ':demo-adoption' ELSE '' END,
  'ACCEPTED', CASE WHEN child_n = 24 THEN 'RESTRICTED' ELSE 'MEMBERS_ONLY' END,
  'Nguồn giả lập để kiểm thử local; không phải chứng cứ thực tế.'
FROM parents CROSS JOIN generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

WITH spouses (n, first_n, second_n) AS (VALUES
  (101,1,2), (102,3,4), (103,5,8), (104,7,9), (105,6,10),
  (106,11,12), (107,13,17), (108,14,18)
)
INSERT INTO family_relationships (id, created_at, updated_at, family_tree_id,
  from_member_id, to_member_id, relationship_type, episode, canonical_key,
  partnership_state, status, visibility, source_note)
SELECT 900000 + t * 1000 + n, now(), now(), 900000 + t,
  900000 + t * 1000 + first_n, 900000 + t * 1000 + second_n, 'SPOUSE', 'demo-marriage',
  'SPOUSE:' || (900000 + t * 1000 + first_n) || ':' || (900000 + t * 1000 + second_n) || ':demo-marriage',
  'ACTIVE', 'ACCEPTED', 'MEMBERS_ONLY', 'Hôn phối giả lập; không suy cha/mẹ từ cạnh SPOUSE.'
FROM spouses CROSS JOIN generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

-- A disputed parent must never create a blood route.
INSERT INTO family_relationships (id, created_at, updated_at, family_tree_id,
  from_member_id, to_member_id, relationship_type, parent_role, parentage_kind, status, visibility, source_note)
SELECT 900000 + t * 1000 + 201, now(), now(), 900000 + t,
  900000 + t * 1000 + 25, 900000 + t * 1000 + 19,
  'PARENT_CHILD', 'FATHER', 'BIOLOGICAL', 'DISPUTED', 'RESTRICTED', 'Ví dụ chứng cứ chưa được chấp nhận.'
FROM generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

WITH orders (n, parent_n, older_n, younger_n) AS (VALUES
  (1,1,5,3), (2,1,3,6), (3,1,6,7),
  (4,11,13,14), (5,11,14,4), (6,11,4,15), (7,11,15,16)
)
INSERT INTO sibling_order_assertions (id, created_at, updated_at, parent_id,
  older_member_id, younger_member_id, source_note, visibility)
SELECT 900000 + t * 1000 + n, now(), now(), 900000 + t * 1000 + parent_n,
  900000 + t * 1000 + older_n, 900000 + t * 1000 + younger_n,
  'Thứ tự có nguồn giả lập trong đúng nhóm cha/mẹ.', 'MEMBERS_ONLY'
FROM orders CROSS JOIN generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

INSERT INTO member_names (id, created_at, updated_at, member_id, name_type,
                         name_value, normalized_value, visibility, source_note)
SELECT 900000 + t, now(), now(), 900000 + t * 1000 + 19,
       'NICKNAME', 'Bé An', 'be an', 'MEMBERS_ONLY', 'Tên gọi giả lập ở nhà.'
FROM generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

INSERT INTO source_evidences (id, created_at, updated_at, family_member_id,
                             title, description, source_type, provided_by_id, visibility)
SELECT 900000 + t, now(), now(), 900000 + t * 1000 + 19,
       'Tài liệu giả lập của An', 'Có thể dùng để thử upload/verify/download file private.',
       'DEMO', 900001, 'MEMBERS_ONLY'
FROM generate_series(1,3) AS t
ON CONFLICT (id) DO NOTHING;

-- Explicit IDs must not make later API inserts collide with demo rows.
SELECT setval(pg_get_serial_sequence('users','id'), GREATEST((SELECT max(id) FROM users), (SELECT last_value FROM users_id_seq)));
SELECT setval(pg_get_serial_sequence('clans','id'), GREATEST((SELECT max(id) FROM clans), (SELECT last_value FROM clans_id_seq)));
SELECT setval(pg_get_serial_sequence('clan_roles','id'), GREATEST((SELECT max(id) FROM clan_roles), (SELECT last_value FROM clan_roles_id_seq)));
SELECT setval(pg_get_serial_sequence('clan_memberships','id'), GREATEST((SELECT max(id) FROM clan_memberships), (SELECT last_value FROM clan_memberships_id_seq)));
SELECT setval(pg_get_serial_sequence('family_trees','id'), GREATEST((SELECT max(id) FROM family_trees), (SELECT last_value FROM family_trees_id_seq)));
SELECT setval(pg_get_serial_sequence('family_members','id'), GREATEST((SELECT max(id) FROM family_members), (SELECT last_value FROM family_members_id_seq)));
SELECT setval(pg_get_serial_sequence('family_relationships','id'), GREATEST((SELECT max(id) FROM family_relationships), (SELECT last_value FROM family_relationships_id_seq)));
SELECT setval(pg_get_serial_sequence('sibling_order_assertions','id'), GREATEST((SELECT max(id) FROM sibling_order_assertions), (SELECT last_value FROM sibling_order_assertions_id_seq)));
SELECT setval(pg_get_serial_sequence('member_names','id'), GREATEST((SELECT max(id) FROM member_names), (SELECT last_value FROM member_names_id_seq)));
SELECT setval(pg_get_serial_sequence('source_evidences','id'), GREATEST((SELECT max(id) FROM source_evidences), (SELECT last_value FROM source_evidences_id_seq)));
COMMIT;

SELECT 'Local demo fixtures ready' AS result,
       (SELECT count(*) FROM family_trees WHERE id BETWEEN 900001 AND 900003) AS trees,
       (SELECT count(*) FROM family_members WHERE family_tree_id BETWEEN 900001 AND 900003) AS members;
