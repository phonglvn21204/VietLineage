-- Align persisted role labels with the genealogy branch. Ownership and membership
-- status remain the authority; this migration does not grant owner permissions.
LOCK TABLE public.clan_roles, public.clan_memberships IN ACCESS EXCLUSIVE MODE;

CREATE TEMPORARY TABLE clan_role_code_mapping ON COMMIT DROP AS
SELECT id AS old_id, clan_id, target_code,
       first_value(id) OVER (
           PARTITION BY clan_id, target_code
           ORDER BY CASE WHEN code = target_code THEN 0
                         WHEN code IN ('LEADER', 'CO_LEADER', 'MEMBER') THEN 1
                         ELSE 2 END, id
       ) AS retained_id
FROM (
    SELECT id, clan_id, code,
           CASE code
               WHEN 'LEADER' THEN 'CLAN_ADMINISTRATOR'
               WHEN 'CO_LEADER' THEN 'CLAN_MANAGER'
               WHEN 'ELDER' THEN 'CLAN_MANAGER'
               WHEN 'MEMBER' THEN 'CLAN_MEMBER'
               WHEN 'GUEST' THEN 'CLAN_MEMBER'
               ELSE code
           END AS target_code
    FROM public.clan_roles
) mapped;

-- Repoint references before consolidating labels that now share a code.
UPDATE public.clan_memberships membership
SET role_id = mapping.retained_id
FROM clan_role_code_mapping mapping
WHERE membership.role_id = mapping.old_id
  AND mapping.old_id <> mapping.retained_id;

DELETE FROM public.clan_roles role
USING clan_role_code_mapping mapping
WHERE role.id = mapping.old_id AND mapping.old_id <> mapping.retained_id;

ALTER TABLE public.clan_roles DROP CONSTRAINT clan_roles_code_check;

UPDATE public.clan_roles role
SET code = mapping.target_code
FROM clan_role_code_mapping mapping
WHERE role.id = mapping.retained_id AND mapping.old_id = mapping.retained_id;

ALTER TABLE public.clan_roles ADD CONSTRAINT clan_roles_code_check
    CHECK (code IN ('CLAN_ADMINISTRATOR', 'CLAN_MANAGER', 'CLAN_MEMBER'));
