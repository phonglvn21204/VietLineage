-- Duplicate review metadata only; historical scaffold rows remain unreconciled.
ALTER TABLE public.duplicate_suggestions
    ADD COLUMN record_origin varchar(32) NOT NULL DEFAULT 'LEGACY_UNRECONCILED',
    ADD COLUMN family_tree_id bigint,
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN observed_tree_version bigint,
    ADD COLUMN observed_source_version bigint,
    ADD COLUMN observed_duplicate_version bigint,
    ADD COLUMN detection_method varchar(64),
    ADD COLUMN context_key varchar(64),
    ADD COLUMN reviewed_at timestamp(6) with time zone;

ALTER TABLE public.duplicate_suggestions
    ADD CONSTRAINT ck_duplicate_review_origin
        CHECK (record_origin IN ('LEGACY_UNRECONCILED','MVP')),
    ADD CONSTRAINT ck_duplicate_review_version CHECK (version >= 0),
    ADD CONSTRAINT ck_duplicate_review_mvp CHECK (
        (record_origin = 'LEGACY_UNRECONCILED' AND family_tree_id IS NULL
            AND observed_tree_version IS NULL AND observed_source_version IS NULL
            AND observed_duplicate_version IS NULL AND detection_method IS NULL
            AND context_key IS NULL AND reviewed_at IS NULL)
        OR
        (record_origin = 'MVP' AND family_tree_id IS NOT NULL
            AND source_member_id < duplicate_member_id AND reviewer_id IS NOT NULL
            AND status IS NOT NULL AND status IN ('PENDING','CONFIRMED','REJECTED')
            AND observed_tree_version IS NOT NULL AND observed_tree_version >= 0
            AND observed_source_version IS NOT NULL AND observed_source_version >= 0
            AND observed_duplicate_version IS NOT NULL AND observed_duplicate_version >= 0
            AND detection_method IS NOT NULL AND detection_method = 'EXACT_NORMALIZED_NAME_CONTEXT_V1'
            AND context_key IS NOT NULL AND regexp_like(context_key, '^[0-9a-f]{64}$')
            AND reviewed_at IS NOT NULL AND note IS NULL AND confidence_score IS NULL)),
    ADD CONSTRAINT uk_duplicate_review_pair
        UNIQUE (family_tree_id,source_member_id,duplicate_member_id),
    ADD CONSTRAINT fk_duplicate_review_tree FOREIGN KEY (family_tree_id)
        REFERENCES public.family_trees(id),
    ADD CONSTRAINT fk_duplicate_review_source_tree FOREIGN KEY (family_tree_id,source_member_id)
        REFERENCES public.family_members(family_tree_id,id),
    ADD CONSTRAINT fk_duplicate_review_candidate_tree FOREIGN KEY (family_tree_id,duplicate_member_id)
        REFERENCES public.family_members(family_tree_id,id);

CREATE INDEX idx_duplicate_review_tree_status_id
    ON public.duplicate_suggestions(family_tree_id,status,id);
CREATE INDEX idx_duplicate_review_candidate
    ON public.duplicate_suggestions(family_tree_id,duplicate_member_id,id);

