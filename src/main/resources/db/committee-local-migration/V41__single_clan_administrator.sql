-- CLAN_ADMINISTRATOR is reserved for the current persisted clan owner.
INSERT INTO public.clan_roles (created_at, updated_at, code, name, clan_id)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'CLAN_MEMBER', 'Clan Member', c.id
FROM public.clans c
WHERE EXISTS (SELECT 1 FROM public.clan_roles r WHERE r.clan_id = c.id AND r.code = 'CLAN_ADMINISTRATOR')
  AND NOT EXISTS (SELECT 1 FROM public.clan_roles r WHERE r.clan_id = c.id AND r.code = 'CLAN_MEMBER');

UPDATE public.clan_memberships m
SET role_id = (SELECT r.id FROM public.clan_roles r WHERE r.clan_id = m.clan_id AND r.code = 'CLAN_MEMBER'),
    updated_at = CURRENT_TIMESTAMP
WHERE m.role_id IN (SELECT r.id FROM public.clan_roles r
                    WHERE r.clan_id = m.clan_id AND r.code = 'CLAN_ADMINISTRATOR')
  AND NOT EXISTS (SELECT 1 FROM public.clans c WHERE c.id = m.clan_id AND c.owner_id = m.user_id);

UPDATE public.clan_memberships m
SET role_id = (SELECT r.id FROM public.clan_roles r WHERE r.clan_id = m.clan_id AND r.code = 'CLAN_ADMINISTRATOR'),
    updated_at = CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM public.clans c WHERE c.id = m.clan_id AND c.owner_id = m.user_id)
  AND EXISTS (SELECT 1 FROM public.clan_roles r WHERE r.clan_id = m.clan_id AND r.code = 'CLAN_ADMINISTRATOR')
  AND m.role_id IS DISTINCT FROM (SELECT r.id FROM public.clan_roles r
                                  WHERE r.clan_id = m.clan_id AND r.code = 'CLAN_ADMINISTRATOR');