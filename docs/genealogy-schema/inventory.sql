-- Read-only inventory; no names, contact details, notes, URLs or tokens in output.
SELECT current_database(), current_setting('server_version');
SELECT table_name FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' ORDER BY table_name;
SELECT table_name,column_name,data_type,character_maximum_length,column_default,is_nullable
FROM information_schema.columns
WHERE table_schema='public' AND (
  (table_name='family_trees' AND column_name IN ('kinship_vocabulary','kinship_junior_address'))
  OR table_name='family_tree_kinship_terms')
ORDER BY table_name,ordinal_position;
SELECT count(*) AS trees, count(*) FILTER (WHERE c.owner_id IS NULL) AS ownerless_trees FROM family_trees t JOIN clans c ON c.id=t.clan_id;
SELECT count(*) AS profiles, count(*) FILTER (WHERE user_id IS NOT NULL) AS unverified_legacy_user_links,
  count(*) FILTER (WHERE date_of_death<date_of_birth) AS impossible_exact_dates FROM family_members;
SELECT r.relationship_type,count(*) AS rows,count(*) FILTER (WHERE r.from_member_id=r.to_member_id) AS self_statements,
  count(*) FILTER (WHERE f.family_tree_id<>t.family_tree_id) AS cross_tree_statements
FROM family_relationships r JOIN family_members f ON f.id=r.from_member_id JOIN family_members t ON t.id=r.to_member_id
GROUP BY r.relationship_type ORDER BY r.relationship_type;
SELECT to_regclass('public.flyway_schema_history') IS NOT NULL AS existing_flyway_history;
