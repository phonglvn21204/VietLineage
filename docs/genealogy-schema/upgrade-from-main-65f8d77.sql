-- One-time upgrade from main 65f8d77 (Hibernate schema). Maintenance mode + verified backup required.

-- No resets, deletes, automatic acceptance or inferred parent directions. Run with psql -1 -v ON_ERROR_STOP=1.

SET lock_timeout='10s';

DO $$ BEGIN IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN RAISE EXCEPTION 'Existing Flyway history requires a separate reviewed migration; do not rewrite/repair it'; END IF; IF to_regclass('public.member_names') IS NOT NULL THEN RAISE EXCEPTION 'Not the supported pre-genealogy schema; inventory and review first'; END IF; END $$;

ALTER TABLE public.change_proposals ADD COLUMN action character varying(255);

ALTER TABLE public.change_proposals ADD COLUMN target_id bigint;

ALTER TABLE public.change_proposals ADD COLUMN version bigint DEFAULT 0 NOT NULL;

ALTER TABLE public.change_proposals ADD COLUMN other_member_id bigint;

ALTER TABLE public.change_proposals ADD COLUMN subject_member_id bigint;

ALTER TABLE public.change_proposals ADD COLUMN target_relationship_id bigint;

ALTER TABLE public.change_reviews ADD COLUMN final_proposal_id bigint;

ALTER TABLE public.family_members ADD COLUMN archived boolean DEFAULT false NOT NULL;

ALTER TABLE public.family_members ADD COLUMN archived_at timestamp(6) without time zone;

ALTER TABLE public.family_members ADD COLUMN birth_calendar character varying(255);

ALTER TABLE public.family_members ADD COLUMN birth_day integer;

ALTER TABLE public.family_members ADD COLUMN birth_leap_month boolean;

ALTER TABLE public.family_members ADD COLUMN birth_month integer;

ALTER TABLE public.family_members ADD COLUMN birth_precision character varying(255);

ALTER TABLE public.family_members ADD COLUMN birth_qualifier character varying(255);

ALTER TABLE public.family_members ADD COLUMN birth_range_end date;

ALTER TABLE public.family_members ADD COLUMN birth_range_start date;

ALTER TABLE public.family_members ADD COLUMN birth_raw_text character varying(255);

ALTER TABLE public.family_members ADD COLUMN birth_year integer;

ALTER TABLE public.family_members ADD COLUMN death_calendar character varying(255);

ALTER TABLE public.family_members ADD COLUMN death_day integer;

ALTER TABLE public.family_members ADD COLUMN death_leap_month boolean;

ALTER TABLE public.family_members ADD COLUMN death_month integer;

ALTER TABLE public.family_members ADD COLUMN death_precision character varying(255);

ALTER TABLE public.family_members ADD COLUMN death_qualifier character varying(255);

ALTER TABLE public.family_members ADD COLUMN death_range_end date;

ALTER TABLE public.family_members ADD COLUMN death_range_start date;

ALTER TABLE public.family_members ADD COLUMN death_raw_text character varying(255);

ALTER TABLE public.family_members ADD COLUMN death_year integer;

ALTER TABLE public.family_members ADD COLUMN life_status character varying(255) DEFAULT 'UNKNOWN'::character varying NOT NULL;

ALTER TABLE public.family_members ADD COLUMN normalized_name character varying(255);

ALTER TABLE public.family_members ADD COLUMN unknown_name boolean DEFAULT false NOT NULL;

ALTER TABLE public.family_members ADD COLUMN version bigint DEFAULT 0 NOT NULL;

ALTER TABLE public.family_members ADD COLUMN visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL;

ALTER TABLE public.family_members ADD COLUMN merged_into_id bigint;

ALTER TABLE public.family_members ADD COLUMN folded_name character varying(255);

ALTER TABLE public.family_members ADD COLUMN normalized_hometown character varying(255);

ALTER TABLE public.family_members ADD COLUMN anniversary_calendar character varying(255);

ALTER TABLE public.family_members ADD COLUMN anniversary_day integer;

ALTER TABLE public.family_members ADD COLUMN anniversary_leap_month boolean;

ALTER TABLE public.family_members ADD COLUMN anniversary_month integer;

ALTER TABLE public.family_members ADD COLUMN anniversary_precision character varying(255);

ALTER TABLE public.family_members ADD COLUMN anniversary_qualifier character varying(255);

ALTER TABLE public.family_members ADD COLUMN anniversary_range_end date;

ALTER TABLE public.family_members ADD COLUMN anniversary_range_start date;

ALTER TABLE public.family_members ADD COLUMN anniversary_raw_text character varying(255);

ALTER TABLE public.family_members ADD COLUMN anniversary_year integer;

ALTER TABLE public.family_members ADD COLUMN direct_identifiers_removed boolean DEFAULT false NOT NULL;

ALTER TABLE public.family_members ADD COLUMN erasure_pending boolean DEFAULT false NOT NULL;

ALTER TABLE public.family_members ADD COLUMN identifiers_removed_at timestamp(6) without time zone;

ALTER TABLE public.family_relationships ADD COLUMN asserted_generations integer;

ALTER TABLE public.family_relationships ADD COLUMN canonical_key character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN episode character varying(100);

ALTER TABLE public.family_relationships ADD COLUMN parent_role character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN parentage_kind character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN partnership_state character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN source_note character varying(2000);

ALTER TABLE public.family_relationships ADD COLUMN status character varying(255) DEFAULT 'DISPUTED'::character varying NOT NULL;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_calendar character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_from_day integer;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_leap_month boolean;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_month integer;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_precision character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_from_qualifier character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_from_range_end date;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_range_start date;

ALTER TABLE public.family_relationships ADD COLUMN valid_from_raw_text character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_from_year integer;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_calendar character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_until_day integer;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_leap_month boolean;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_month integer;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_precision character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_until_qualifier character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_until_range_end date;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_range_start date;

ALTER TABLE public.family_relationships ADD COLUMN valid_until_raw_text character varying(255);

ALTER TABLE public.family_relationships ADD COLUMN valid_until_year integer;

ALTER TABLE public.family_relationships ADD COLUMN version bigint DEFAULT 0 NOT NULL;

ALTER TABLE public.family_relationships ADD COLUMN visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL;

ALTER TABLE public.family_relationships ADD COLUMN family_tree_id bigint;

ALTER TABLE public.family_trees ADD COLUMN kinship_policy character varying(255) DEFAULT 'DESCRIPTIVE'::character varying NOT NULL;

ALTER TABLE public.family_trees ADD COLUMN kinship_vocabulary character varying(32) DEFAULT 'NORTHERN'::character varying NOT NULL;

ALTER TABLE public.family_trees ADD COLUMN kinship_junior_address character varying(16) DEFAULT 'CHAU'::character varying NOT NULL;

CREATE TABLE public.family_tree_kinship_terms (
    tree_id bigint NOT NULL,
    term_code character varying(64) NOT NULL,
    label character varying(40) NOT NULL,
    CONSTRAINT family_tree_kinship_terms_pkey PRIMARY KEY (tree_id, term_code),
    CONSTRAINT fk_family_tree_kinship_terms_tree FOREIGN KEY (tree_id) REFERENCES public.family_trees(id),
    CONSTRAINT ck_family_tree_kinship_terms_code CHECK (term_code IN (
        'PATERNAL_OLDER_BROTHER', 'PATERNAL_YOUNGER_BROTHER',
        'PATERNAL_OLDER_SISTER', 'PATERNAL_YOUNGER_SISTER',
        'MATERNAL_OLDER_BROTHER', 'MATERNAL_YOUNGER_BROTHER',
        'MATERNAL_OLDER_SISTER', 'MATERNAL_YOUNGER_SISTER',
        'PATERNAL_OLDER_BROTHER_SPOUSE', 'PATERNAL_YOUNGER_BROTHER_SPOUSE',
        'PATERNAL_OLDER_SISTER_SPOUSE', 'PATERNAL_YOUNGER_SISTER_SPOUSE',
        'MATERNAL_OLDER_BROTHER_SPOUSE', 'MATERNAL_YOUNGER_BROTHER_SPOUSE',
        'MATERNAL_OLDER_SISTER_SPOUSE', 'MATERNAL_YOUNGER_SISTER_SPOUSE')),
    CONSTRAINT ck_family_tree_kinship_terms_label CHECK (
        length(btrim(label)) > 0 AND label !~ '[[:cntrl:]<>]')
);

ALTER TABLE public.family_trees ADD COLUMN version bigint DEFAULT 0 NOT NULL;

ALTER TABLE public.family_trees ADD COLUMN anniversary_day30policy character varying(255) DEFAULT 'UNSPECIFIED'::character varying NOT NULL;

ALTER TABLE public.family_trees ADD COLUMN anniversary_leap_policy character varying(255) DEFAULT 'UNSPECIFIED'::character varying NOT NULL;

CREATE TABLE public.member_account_links (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    confirmed_at timestamp(6) without time zone,
    revoked_at timestamp(6) without time zone,
    status character varying(255) NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    confirmed_member_id bigint,
    confirmed_user_id bigint,
    family_tree_id bigint NOT NULL,
    member_id bigint NOT NULL,
    proposed_by_id bigint NOT NULL,
    revoked_by_id bigint,
    target_user_id bigint NOT NULL,
    CONSTRAINT member_account_links_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'REVOKED'::character varying])::text[])))
);

CREATE TABLE public.member_merge_records (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    after_json text,
    before_json text,
    actor_id bigint NOT NULL,
    family_tree_id bigint NOT NULL,
    source_member_id bigint NOT NULL,
    target_member_id bigint NOT NULL
);

CREATE TABLE public.member_names (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    name_type character varying(50) NOT NULL,
    normalized_value character varying(255) NOT NULL,
    name_value character varying(255) NOT NULL,
    visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL,
    member_id bigint NOT NULL,
    source_note text,
    CONSTRAINT member_names_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);

CREATE TABLE public.member_privacy_requests (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    completed_at timestamp(6) without time zone,
    external_copies_attested boolean NOT NULL,
    purge_not_before timestamp(6) without time zone,
    reason character varying(2000),
    status character varying(255) NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    family_tree_id bigint NOT NULL,
    member_id bigint NOT NULL,
    requester_id bigint NOT NULL,
    reviewer_id bigint,
    CONSTRAINT member_privacy_requests_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'PROCESSING'::character varying, 'REQUIRES_MANUAL_REVIEW'::character varying, 'COMPLETED'::character varying])::text[])))
);

CREATE TABLE public.relationship_evidences (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    evidence_id bigint NOT NULL,
    relationship_id bigint NOT NULL
);

CREATE TABLE public.sibling_order_assertions (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    source_note character varying(2000) NOT NULL,
    visibility character varying(255) NOT NULL,
    older_member_id bigint NOT NULL,
    parent_id bigint NOT NULL,
    younger_member_id bigint NOT NULL,
    version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT sibling_order_assertions_check CHECK ((older_member_id <> younger_member_id)),
    CONSTRAINT sibling_order_assertions_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])))
);

ALTER TABLE public.source_evidences ADD COLUMN file_content_type character varying(255);

ALTER TABLE public.source_evidences ADD COLUMN file_size bigint;

ALTER TABLE public.source_evidences ADD COLUMN file_verified_at timestamp(6) without time zone;

ALTER TABLE public.source_evidences ADD COLUMN private_object_key character varying(512);

ALTER TABLE public.source_evidences ADD COLUMN version bigint DEFAULT 0 NOT NULL;

ALTER TABLE public.source_evidences ADD COLUMN visibility character varying(255) DEFAULT 'RESTRICTED'::character varying NOT NULL;

ALTER TABLE public.source_evidences ADD COLUMN checked_by_id bigint;

ALTER TABLE public.source_evidences ADD COLUMN provided_by_id bigint;

UPDATE public.family_relationships r SET family_tree_id=f.family_tree_id FROM public.family_members f, public.family_members t WHERE r.from_member_id=f.id AND r.to_member_id=t.id AND f.family_tree_id=t.family_tree_id;

-- Cross-tree endpoints keep family_tree_id NULL. Every legacy statement stays DISPUTED/RESTRICTED; owner re-submits through typed API.

UPDATE public.family_relationships SET status='DISPUTED',visibility='RESTRICTED',canonical_key=NULL;

UPDATE public.family_members SET life_status=CASE WHEN date_of_death IS NULL THEN 'UNKNOWN' ELSE 'DECEASED' END, visibility='RESTRICTED';

UPDATE public.family_members SET birth_calendar='SOLAR',birth_precision='DAY',birth_qualifier='EXACT',birth_year=extract(year from date_of_birth),birth_month=extract(month from date_of_birth),birth_day=extract(day from date_of_birth) WHERE date_of_birth IS NOT NULL;

UPDATE public.family_members SET death_calendar='SOLAR',death_precision='DAY',death_qualifier='EXACT',death_year=extract(year from date_of_death),death_month=extract(month from date_of_death),death_day=extract(day from date_of_death) WHERE date_of_death IS NOT NULL;

-- normalized/folded values are rebuilt by the Java maintenance command, using the same Unicode normalizer as search.

ALTER TABLE public.change_proposals ADD CONSTRAINT change_proposals_action_check CHECK (((action)::text = ANY ((ARRAY['PATCH_MEMBER'::character varying, 'CREATE_RELATIONSHIP'::character varying, 'PATCH_RELATIONSHIP'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_anniversary_calendar_check CHECK (((anniversary_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_anniversary_precision_check CHECK (((anniversary_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_anniversary_qualifier_check CHECK (((anniversary_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_birth_calendar_check CHECK (((birth_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_birth_precision_check CHECK (((birth_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_birth_qualifier_check CHECK (((birth_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_death_calendar_check CHECK (((death_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_death_precision_check CHECK (((death_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_death_qualifier_check CHECK (((death_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_life_status_check CHECK (((life_status)::text = ANY ((ARRAY['ALIVE'::character varying, 'DECEASED'::character varying, 'UNKNOWN'::character varying, 'MISSING'::character varying])::text[])));

ALTER TABLE public.family_members ADD CONSTRAINT family_members_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_check CHECK (((status <> 'ACCEPTED') OR (from_member_id <> to_member_id)));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_parent_role_check CHECK (((parent_role)::text = ANY ((ARRAY['FATHER'::character varying, 'MOTHER'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_parentage_kind_check CHECK (((parentage_kind)::text = ANY ((ARRAY['BIOLOGICAL'::character varying, 'ADOPTIVE'::character varying, 'LEGAL'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_partnership_state_check CHECK (((partnership_state)::text = ANY ((ARRAY['ACTIVE'::character varying, 'DIVORCED'::character varying, 'SEPARATED'::character varying, 'WIDOWED'::character varying, 'ANNULLED'::character varying, 'ENDED'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_relationships DROP CONSTRAINT family_relationships_relationship_type_check;

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_relationship_type_check CHECK (((relationship_type)::text = ANY ((ARRAY['PARENT_CHILD'::character varying, 'SPOUSE'::character varying, 'PARTNER'::character varying, 'GUARDIAN'::character varying, 'FOSTER_CARE'::character varying, 'SIBLING_ASSERTION'::character varying, 'ANCESTOR_ASSERTION'::character varying, 'ADOPTIVE_PARENT'::character varying, 'ADOPTIVE_CHILD'::character varying, 'SIBLING'::character varying, 'GRANDPARENT_GRANDCHILD'::character varying, 'OTHER'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_status_check CHECK (((status)::text = ANY ((ARRAY['PROPOSED'::character varying, 'ACCEPTED'::character varying, 'DISPUTED'::character varying, 'REJECTED'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_from_calendar_check CHECK (((valid_from_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_from_precision_check CHECK (((valid_from_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_from_qualifier_check CHECK (((valid_from_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_until_calendar_check CHECK (((valid_until_calendar)::text = ANY ((ARRAY['SOLAR'::character varying, 'LUNAR'::character varying, 'UNSPECIFIED'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_until_precision_check CHECK (((valid_until_precision)::text = ANY ((ARRAY['DAY'::character varying, 'MONTH'::character varying, 'YEAR'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_valid_until_qualifier_check CHECK (((valid_until_qualifier)::text = ANY ((ARRAY['EXACT'::character varying, 'APPROXIMATE'::character varying, 'BEFORE'::character varying, 'AFTER'::character varying, 'RANGE'::character varying, 'UNKNOWN'::character varying])::text[])));

ALTER TABLE public.family_relationships ADD CONSTRAINT family_relationships_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])));

ALTER TABLE public.family_trees ADD CONSTRAINT family_trees_anniversary_day30policy_check CHECK (((anniversary_day30policy)::text = ANY ((ARRAY['UNSPECIFIED'::character varying, 'EXACT_ONLY'::character varying, 'LAST_DAY'::character varying])::text[])));

ALTER TABLE public.family_trees ADD CONSTRAINT family_trees_anniversary_leap_policy_check CHECK (((anniversary_leap_policy)::text = ANY ((ARRAY['UNSPECIFIED'::character varying, 'LEAP_ONLY'::character varying, 'REGULAR_MONTH'::character varying, 'BOTH'::character varying])::text[])));

ALTER TABLE public.family_trees ADD CONSTRAINT family_trees_kinship_policy_check CHECK (((kinship_policy)::text = ANY ((ARRAY['DESCRIPTIVE'::character varying, 'PARENT_ORDER'::character varying, 'AGE_ORDER'::character varying])::text[])));

ALTER TABLE public.family_trees ADD CONSTRAINT ck_family_trees_kinship_vocabulary CHECK (kinship_vocabulary IN ('NORTHERN', 'CENTRAL', 'SOUTHERN'));

ALTER TABLE public.family_trees ADD CONSTRAINT ck_family_trees_kinship_junior_address CHECK (kinship_junior_address IN ('CHAU', 'CON'));

ALTER TABLE public.source_evidences ADD CONSTRAINT source_evidences_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['MEMBERS_ONLY'::character varying, 'RESTRICTED'::character varying])::text[])));

ALTER TABLE public.member_account_links ADD CONSTRAINT member_account_links_pkey PRIMARY KEY (id);

ALTER TABLE public.member_merge_records ADD CONSTRAINT member_merge_records_pkey PRIMARY KEY (id);

ALTER TABLE public.member_names ADD CONSTRAINT member_names_pkey PRIMARY KEY (id);

ALTER TABLE public.member_privacy_requests ADD CONSTRAINT member_privacy_requests_pkey PRIMARY KEY (id);

ALTER TABLE public.relationship_evidences ADD CONSTRAINT relationship_evidences_pkey PRIMARY KEY (id);

ALTER TABLE public.sibling_order_assertions ADD CONSTRAINT sibling_order_assertions_pkey PRIMARY KEY (id);

ALTER TABLE public.member_account_links ADD CONSTRAINT uk_confirmed_member UNIQUE (confirmed_member_id);

ALTER TABLE public.member_account_links ADD CONSTRAINT uk_confirmed_user_tree UNIQUE (family_tree_id, confirmed_user_id);

ALTER TABLE public.change_reviews ADD CONSTRAINT uk_final_proposal_review UNIQUE (final_proposal_id);

ALTER TABLE public.member_names ADD CONSTRAINT uk_member_name_value UNIQUE (member_id, name_value, name_type);

ALTER TABLE public.family_members ADD CONSTRAINT uk_member_tree_id UNIQUE (family_tree_id, id);

ALTER TABLE public.family_relationships ADD CONSTRAINT uk_relationship_canonical UNIQUE (family_tree_id, canonical_key);

ALTER TABLE public.relationship_evidences ADD CONSTRAINT uk_relationship_evidence UNIQUE (relationship_id, evidence_id);

ALTER TABLE public.sibling_order_assertions ADD CONSTRAINT uk_sibling_order UNIQUE (parent_id, older_member_id, younger_member_id);

ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fk147jbm1vdlqay2pyndkltp9vs FOREIGN KEY (member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fk1kg4xp7v1nd0fh8i7lo6u68c7 FOREIGN KEY (member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_merge_records ADD CONSTRAINT fk2e0w52ectyprycrc89dhjkq49 FOREIGN KEY (source_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fk3aclpdve3tu9pdoh1d9m6rjlw FOREIGN KEY (revoked_by_id) REFERENCES public.users(id);

ALTER TABLE public.family_members ADD CONSTRAINT fk42yqefv0bw15totp6advmctl FOREIGN KEY (merged_into_id) REFERENCES public.family_members(id);

ALTER TABLE public.source_evidences ADD CONSTRAINT fk49wrxdx0i1mj0ufptd0e62p0c FOREIGN KEY (provided_by_id) REFERENCES public.users(id);

ALTER TABLE public.change_proposals ADD CONSTRAINT fk53bpost70mbnecxni1roox1xq FOREIGN KEY (other_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fk5bkj7gxkyq7d0o2xcp4xb8j6b FOREIGN KEY (confirmed_user_id) REFERENCES public.users(id);

ALTER TABLE public.source_evidences ADD CONSTRAINT fk7ynpnrw7qaw55lwdtm0tiu4ry FOREIGN KEY (checked_by_id) REFERENCES public.users(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fk86uxe1lw7rfh1f8pmte0gxu04 FOREIGN KEY (proposed_by_id) REFERENCES public.users(id);

ALTER TABLE public.family_relationships ADD CONSTRAINT fk8mytqjv4x4bf8ot2903ggshms FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fk9ryimrtv8vp43qcwwvgtjx16 FOREIGN KEY (target_user_id) REFERENCES public.users(id);

ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fkdk45fk1ern29cetkh5kdeeu6 FOREIGN KEY (reviewer_id) REFERENCES public.users(id);

ALTER TABLE public.member_merge_records ADD CONSTRAINT fkeuiv7j8ndv1wqktw5nm9r0o3 FOREIGN KEY (target_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fkf06aup4dpvwqsla310lwdj2oj FOREIGN KEY (confirmed_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_merge_records ADD CONSTRAINT fkgcg2as67srwd47cxqxm8e13fs FOREIGN KEY (actor_id) REFERENCES public.users(id);

ALTER TABLE public.sibling_order_assertions ADD CONSTRAINT fkgempgrfie5pb91uuybw24ln3j FOREIGN KEY (younger_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_names ADD CONSTRAINT fkh3sagugxfol9fkvrmt8ruk67y FOREIGN KEY (member_id) REFERENCES public.family_members(id);

ALTER TABLE public.relationship_evidences ADD CONSTRAINT fkhsyjynhlgrp08te4uc7a89265 FOREIGN KEY (evidence_id) REFERENCES public.source_evidences(id);

ALTER TABLE public.member_merge_records ADD CONSTRAINT fkhtt52pxb84idd7cg63frqkkb FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);

ALTER TABLE public.member_account_links ADD CONSTRAINT fkjuw4yjtfmva7asgj2lko7esv2 FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);

ALTER TABLE public.change_proposals ADD CONSTRAINT fkkkwy0htsr4a0xn8x3609yeam4 FOREIGN KEY (subject_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.change_proposals ADD CONSTRAINT fkmhna08e4mvg7kg4kmpk577a4t FOREIGN KEY (target_relationship_id) REFERENCES public.family_relationships(id);

ALTER TABLE public.sibling_order_assertions ADD CONSTRAINT fkn7y494kjsbd1a9bh7wna7ptyx FOREIGN KEY (parent_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fkn83jxbk65ddvf57pn3jub086g FOREIGN KEY (family_tree_id) REFERENCES public.family_trees(id);

ALTER TABLE public.relationship_evidences ADD CONSTRAINT fko36n9nrm46t93h95agaex6l6i FOREIGN KEY (relationship_id) REFERENCES public.family_relationships(id);

ALTER TABLE public.sibling_order_assertions ADD CONSTRAINT fkrpf5gr04on9e7ks2r0so8drre FOREIGN KEY (older_member_id) REFERENCES public.family_members(id);

ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fkse054labncph0a7mi4ood85tm FOREIGN KEY (requester_id) REFERENCES public.users(id);

CREATE INDEX idx_member_names_search ON public.member_names USING btree (member_id, normalized_value);

CREATE INDEX idx_member_tree_visibility ON public.family_members USING btree (family_tree_id, archived, visibility);

CREATE INDEX idx_relationship_tree_status ON public.family_relationships USING btree (family_tree_id, status);

-- Additional PostgreSQL guards; application tree locks still enforce ancestry/order cycles.
ALTER TABLE public.family_relationships ADD CONSTRAINT fk_relationship_from_tree FOREIGN KEY (family_tree_id,from_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.family_relationships ADD CONSTRAINT fk_relationship_to_tree FOREIGN KEY (family_tree_id,to_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.family_members ADD CONSTRAINT fk_member_merge_tree FOREIGN KEY (family_tree_id,merged_into_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_account_links ADD CONSTRAINT fk_account_link_member_tree FOREIGN KEY (family_tree_id,member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_account_links ADD CONSTRAINT ck_account_confirmation CHECK ((status='CONFIRMED' AND confirmed_user_id=target_user_id AND confirmed_member_id=member_id AND confirmed_user_id IS NOT NULL AND confirmed_member_id IS NOT NULL) OR (status<>'CONFIRMED' AND confirmed_user_id IS NULL AND confirmed_member_id IS NULL));
ALTER TABLE public.member_privacy_requests ADD CONSTRAINT fk_privacy_member_tree FOREIGN KEY (family_tree_id,member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_merge_records ADD CONSTRAINT fk_merge_source_tree FOREIGN KEY (family_tree_id,source_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.member_merge_records ADD CONSTRAINT fk_merge_target_tree FOREIGN KEY (family_tree_id,target_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_proposals ADD CONSTRAINT fk_proposal_subject_tree FOREIGN KEY (family_tree_id,subject_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_proposals ADD CONSTRAINT fk_proposal_other_tree FOREIGN KEY (family_tree_id,other_member_id) REFERENCES public.family_members(family_tree_id,id);
ALTER TABLE public.change_reviews ADD CONSTRAINT ck_final_review_subject CHECK (final_proposal_id IS NULL OR final_proposal_id=proposal_id);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_relationship CHECK (status<>'ACCEPTED' OR (family_tree_id IS NOT NULL AND canonical_key IS NOT NULL AND source_note IS NOT NULL AND length(btrim(source_note))>0 AND relationship_type NOT IN ('ADOPTIVE_PARENT','ADOPTIVE_CHILD','SIBLING','GRANDPARENT_GRANDCHILD')));
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_parent_fields CHECK (status<>'ACCEPTED' OR relationship_type<>'PARENT_CHILD' OR (parentage_kind IS NOT NULL AND parent_role IS NOT NULL AND (parentage_kind='BIOLOGICAL' OR episode IS NOT NULL)));
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_symmetric_pair CHECK (status<>'ACCEPTED' OR relationship_type NOT IN ('SPOUSE','PARTNER','SIBLING_ASSERTION') OR from_member_id<to_member_id);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_accepted_episode CHECK (status<>'ACCEPTED' OR relationship_type NOT IN ('SPOUSE','PARTNER') OR episode IS NOT NULL);
ALTER TABLE public.family_relationships ADD CONSTRAINT ck_canonical_inactive CHECK (status='ACCEPTED' OR canonical_key IS NULL);
CREATE UNIQUE INDEX uk_accepted_biological_parent ON public.family_relationships(family_tree_id,to_member_id,parent_role) WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL' AND parent_role IN ('FATHER','MOTHER');
CREATE UNIQUE INDEX uk_accepted_biological_pair ON public.family_relationships(family_tree_id,from_member_id,to_member_id) WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL';
CREATE INDEX idx_member_merged_into ON public.family_members(merged_into_id) WHERE merged_into_id IS NOT NULL;


-- Sequence/default wiring for every newly created identity table.
CREATE SEQUENCE public.member_account_links_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.member_account_links_id_seq OWNED BY public.member_account_links.id;

ALTER TABLE ONLY public.member_account_links ALTER COLUMN id SET DEFAULT nextval('public.member_account_links_id_seq'::regclass);

CREATE SEQUENCE public.member_merge_records_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.member_merge_records_id_seq OWNED BY public.member_merge_records.id;

ALTER TABLE ONLY public.member_merge_records ALTER COLUMN id SET DEFAULT nextval('public.member_merge_records_id_seq'::regclass);

CREATE SEQUENCE public.member_names_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.member_names_id_seq OWNED BY public.member_names.id;

ALTER TABLE ONLY public.member_names ALTER COLUMN id SET DEFAULT nextval('public.member_names_id_seq'::regclass);

CREATE SEQUENCE public.member_privacy_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.member_privacy_requests_id_seq OWNED BY public.member_privacy_requests.id;

ALTER TABLE ONLY public.member_privacy_requests ALTER COLUMN id SET DEFAULT nextval('public.member_privacy_requests_id_seq'::regclass);

CREATE SEQUENCE public.relationship_evidences_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.relationship_evidences_id_seq OWNED BY public.relationship_evidences.id;

ALTER TABLE ONLY public.relationship_evidences ALTER COLUMN id SET DEFAULT nextval('public.relationship_evidences_id_seq'::regclass);

CREATE SEQUENCE public.sibling_order_assertions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.sibling_order_assertions_id_seq OWNED BY public.sibling_order_assertions.id;

ALTER TABLE ONLY public.sibling_order_assertions ALTER COLUMN id SET DEFAULT nextval('public.sibling_order_assertions_id_seq'::regclass);
