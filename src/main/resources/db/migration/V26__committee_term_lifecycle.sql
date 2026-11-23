ALTER TABLE public.clan_committee_terms
    DROP CONSTRAINT ck_clan_committee_terms_status;

ALTER TABLE public.clan_committee_terms
    ADD CONSTRAINT ck_clan_committee_terms_status
    CHECK (status IN ('DRAFT', 'PAST', 'CURRENT'));

ALTER TABLE public.clan_committee_memberships
    DROP CONSTRAINT uk_clan_committee_memberships_term_family_member;

CREATE INDEX idx_clan_committee_memberships_person_period
    ON public.clan_committee_memberships (term_id, family_member_id, start_date, end_date);
