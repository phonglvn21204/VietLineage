-- 1. Upgrade clan_committee_terms: add status with 'PAST'/'CURRENT' and unique current index per clan
ALTER TABLE public.clan_committee_terms
    ADD COLUMN status varchar(32) NOT NULL DEFAULT 'PAST';

ALTER TABLE public.clan_committee_terms
    ADD CONSTRAINT ck_clan_committee_terms_status CHECK (status IN ('PAST', 'CURRENT'));

CREATE UNIQUE INDEX uk_clan_committee_terms_current
    ON public.clan_committee_terms (clan_id)
    WHERE (status = 'CURRENT');

-- 2. Upgrade clan_committee_memberships:
ALTER TABLE public.clan_committee_memberships
    DROP CONSTRAINT IF EXISTS uk_clan_committee_memberships_term_member;

ALTER TABLE public.clan_committee_memberships
    DROP CONSTRAINT IF EXISTS fkiw9lh726w5kppdmsrj880if50;

ALTER TABLE public.clan_committee_memberships
    RENAME COLUMN member_id TO user_id;

ALTER TABLE public.clan_committee_memberships
    ALTER COLUMN user_id DROP NOT NULL;

ALTER TABLE public.clan_committee_memberships
    ADD CONSTRAINT fk_clan_committee_memberships_user FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE SET NULL;

ALTER TABLE public.clan_committee_memberships
    ADD COLUMN family_member_id bigint NOT NULL REFERENCES public.family_members(id) ON DELETE CASCADE;

ALTER TABLE public.clan_committee_memberships
    ADD COLUMN custom_position_title varchar(255);

ALTER TABLE public.clan_committee_memberships
    ALTER COLUMN position TYPE varchar(32);

ALTER TABLE public.clan_committee_memberships
    ALTER COLUMN position SET NOT NULL;

ALTER TABLE public.clan_committee_memberships
    ADD CONSTRAINT ck_clan_committee_position CHECK (position IN ('CLAN_HEAD', 'DEPUTY_HEAD', 'SECRETARY', 'TREASURER', 'MEMBER', 'OTHER'));

ALTER TABLE public.clan_committee_memberships
    ADD CONSTRAINT uk_clan_committee_memberships_term_family_member UNIQUE (term_id, family_member_id);

CREATE INDEX idx_clan_committee_memberships_term ON public.clan_committee_memberships(term_id);
CREATE INDEX idx_clan_committee_memberships_family_member ON public.clan_committee_memberships(family_member_id);
CREATE INDEX idx_clan_committee_memberships_user ON public.clan_committee_memberships(user_id);
