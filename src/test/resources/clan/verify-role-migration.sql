-- Run with psql -X -v ON_ERROR_STOP=1 -f this-file against a NEW disposable DB.
-- Each test rolls back its fixture and the migration.
BEGIN;
DO $$
BEGIN
    IF current_database() NOT LIKE 'role_migration_verify_%'
       OR EXISTS (SELECT FROM information_schema.tables WHERE table_schema = 'public') THEN
        RAISE EXCEPTION 'Requires a new empty role_migration_verify_ database';
    END IF;
END $$;

CREATE TABLE public.clan_roles (
    id bigint PRIMARY KEY, clan_id bigint NOT NULL, code varchar(255) NOT NULL,
    name varchar(255) NOT NULL, description varchar(255),
    CONSTRAINT uk_clan_roles_clan_code UNIQUE (clan_id, code),
    CONSTRAINT clan_roles_code_check CHECK (code IN (
        'LEADER', 'CO_LEADER', 'ELDER', 'MEMBER', 'GUEST',
        'CLAN_ADMINISTRATOR', 'CLAN_MANAGER', 'CLAN_MEMBER'))
);
CREATE TABLE public.clan_memberships (
    id bigint PRIMARY KEY, clan_id bigint NOT NULL, user_id bigint NOT NULL,
    status varchar(255), role_id bigint REFERENCES public.clan_roles(id)
);
CREATE TABLE public.clans (id bigint PRIMARY KEY, owner_id bigint);
INSERT INTO public.clans VALUES (1, 101), (2, 201), (3, NULL);
INSERT INTO public.clan_roles (id, clan_id, code, name, description) VALUES
    (1,1,'LEADER','One','Keep one'), (2,1,'CO_LEADER','Two','Keep two'),
    (3,1,'ELDER','Three',NULL), (4,1,'MEMBER','Four','Keep four'),
    (5,1,'GUEST','Five',NULL), (6,1,'CLAN_ADMINISTRATOR','Custom admin','Keep custom'),
    (11,2,'LEADER','Eleven',NULL), (12,2,'ELDER','Twelve',NULL),
    (13,2,'GUEST','Thirteen',NULL), (14,2,'MEMBER','Fourteen',NULL);
INSERT INTO public.clan_memberships
    SELECT id, clan_id, 1000+id,
           CASE WHEN code='GUEST' THEN 'BANNED' WHEN code='ELDER' THEN 'PENDING' ELSE 'ACTIVE' END, id
    FROM public.clan_roles;
INSERT INTO public.clan_memberships VALUES (99,3,1099,'INACTIVE',NULL);
CREATE TEMP TABLE previous_memberships AS
    SELECT id, clan_id, user_id, status FROM public.clan_memberships;
CREATE TEMP TABLE previous_owners AS SELECT * FROM public.clans;

\ir ../../../main/resources/db/migration/V11__clan_role_codes.sql

DO $$
BEGIN
    IF (SELECT count(*) FROM public.clan_roles) <> 6
       OR (SELECT array_agg(id ORDER BY id) FROM public.clan_roles) <> ARRAY[2,4,6,11,12,14]::bigint[]
       OR EXISTS (
           SELECT FROM public.clan_roles
           WHERE code NOT IN ('CLAN_ADMINISTRATOR','CLAN_MANAGER','CLAN_MEMBER'))
       OR EXISTS (
           SELECT FROM public.clan_memberships m JOIN public.clan_roles r ON m.role_id=r.id
           WHERE m.clan_id<>r.clan_id)
       OR (SELECT role_id FROM public.clan_memberships WHERE id=1) <> 6
       OR (SELECT role_id FROM public.clan_memberships WHERE id=3) <> 2
       OR (SELECT role_id FROM public.clan_memberships WHERE id=5) <> 4
       OR (SELECT role_id FROM public.clan_memberships WHERE id=13) <> 14
       OR (SELECT role_id FROM public.clan_memberships WHERE id=99) IS NOT NULL THEN
        RAISE EXCEPTION 'Role conversion or per-clan consolidation failed';
    END IF;
    IF EXISTS ((SELECT id,clan_id,user_id,status FROM public.clan_memberships EXCEPT SELECT * FROM previous_memberships)
               UNION ALL (SELECT * FROM previous_memberships EXCEPT SELECT id,clan_id,user_id,status FROM public.clan_memberships))
       OR EXISTS ((SELECT * FROM public.clans EXCEPT SELECT * FROM previous_owners)
                  UNION ALL (SELECT * FROM previous_owners EXCEPT SELECT * FROM public.clans))
       OR (SELECT description FROM public.clan_roles WHERE id=6) <> 'Keep custom' THEN
        RAISE EXCEPTION 'Membership authority or retained role metadata changed';
    END IF;
    BEGIN
        INSERT INTO public.clan_roles VALUES (100,3,'LEADER','Invalid',NULL);
        RAISE EXCEPTION 'Old role code was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
END $$;

-- Both lineages must have equivalent SQL; running the fresh payload again also
-- verifies that already-normalized roles and references remain stable.
CREATE TEMP TABLE normalized_roles AS SELECT * FROM public.clan_roles;
DROP TABLE clan_role_code_mapping;
\ir ../../../main/resources/db/fresh-upgrades/V8__clan_role_codes.sql
DO $$
BEGIN
    IF EXISTS ((SELECT * FROM public.clan_roles EXCEPT SELECT * FROM normalized_roles)
               UNION ALL (SELECT * FROM normalized_roles EXCEPT SELECT * FROM public.clan_roles)) THEN
        RAISE EXCEPTION 'Normalized role rows changed';
    END IF;
END $$;
ROLLBACK;
