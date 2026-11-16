-- Report foundation only. Operational intake/reviewer/action policies remain fail-closed.
ALTER TABLE public.clan_websites ADD CONSTRAINT uk_rpt_website_clan_id UNIQUE(clan_id,id);
ALTER TABLE public.posts ADD CONSTRAINT uk_rpt_post_website_id UNIQUE(website_id,id);
ALTER TABLE public.family_trees ADD CONSTRAINT uk_rpt_tree_clan_id UNIQUE(clan_id,id);
ALTER TABLE public.family_relationships ADD CONSTRAINT uk_rpt_relationship_tree_id UNIQUE(family_tree_id,id);

ALTER TABLE public.reports
    ADD COLUMN record_origin varchar(32) NOT NULL DEFAULT 'LEGACY_UNTRUSTED',
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN submitted_at timestamptz,
    ADD COLUMN changed_at timestamptz,
    ADD COLUMN clan_id bigint,
    ADD COLUMN tree_id bigint,
    ADD COLUMN website_scope_id bigint,
    ADD COLUMN live_clan_id bigint,
    ADD COLUMN live_tree_id bigint,
    ADD COLUMN live_website_id bigint,
    ADD COLUMN live_post_id bigint,
    ADD COLUMN live_member_id bigint,
    ADD COLUMN live_relationship_id bigint,
    ADD COLUMN concerns_owner boolean,
    ADD COLUMN request_id uuid,
    ADD COLUMN request_fingerprint varchar(64),
    ADD COLUMN fingerprint_version integer,
    ADD COLUMN fingerprint_key_id varchar(64),
    ADD COLUMN reviewer_id bigint,
    ADD COLUMN review_started_at timestamptz,
    ADD COLUMN outcome_code varchar(32),
    ADD COLUMN open_target_type varchar(255),
    ADD COLUMN open_target_id bigint,
    ADD COLUMN description_scrubbed_at timestamptz,
    ADD CONSTRAINT ck_report_origin CHECK(record_origin IN ('LEGACY_UNTRUSTED','MVP')),
    ADD CONSTRAINT ck_report_version CHECK(version>=0),
    ADD CONSTRAINT uk_report_request UNIQUE(reporter_id,request_id),
    ADD CONSTRAINT uk_report_open UNIQUE(reporter_id,open_target_type,open_target_id),
    ADD CONSTRAINT fk_report_reviewer FOREIGN KEY(reviewer_id) REFERENCES public.users(id),
    ADD CONSTRAINT fk_report_live_website FOREIGN KEY(live_clan_id,live_website_id)
        REFERENCES public.clan_websites(clan_id,id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_report_live_post FOREIGN KEY(live_website_id,live_post_id)
        REFERENCES public.posts(website_id,id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_report_live_tree FOREIGN KEY(live_clan_id,live_tree_id)
        REFERENCES public.family_trees(clan_id,id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_report_live_member FOREIGN KEY(live_tree_id,live_member_id)
        REFERENCES public.family_members(family_tree_id,id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_report_live_relationship FOREIGN KEY(live_tree_id,live_relationship_id)
        REFERENCES public.family_relationships(family_tree_id,id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_report_mvp_fields CHECK(record_origin<>'MVP' OR (
        status IS NOT NULL AND clan_id IS NOT NULL AND clan_id>0 AND target_id>0
        AND target_type IN ('CLAN_WEBSITE','POST','FAMILY_MEMBER','FAMILY_RELATIONSHIP')
        AND submitted_at IS NOT NULL AND changed_at IS NOT NULL AND changed_at>=submitted_at
        AND concerns_owner IS NOT NULL AND request_id IS NOT NULL
        AND request_fingerprint IS NOT NULL AND request_fingerprint ~ '^[a-f0-9]{64}$'
        AND fingerprint_version IS NOT NULL AND fingerprint_version=1
        AND fingerprint_key_id IS NOT NULL AND fingerprint_key_id ~ '^[A-Za-z0-9_-]{1,64}$'
        AND ((description_scrubbed_at IS NULL AND description IS NOT NULL AND length(btrim(description)) BETWEEN 10 AND 4000)
            OR (description_scrubbed_at IS NOT NULL AND description IS NULL
                AND description_scrubbed_at BETWEEN submitted_at AND changed_at)))),
    ADD CONSTRAINT ck_report_open_key CHECK(
        (record_origin='MVP' AND status IN ('PENDING','REVIEWING')
            AND open_target_type IS NOT NULL AND open_target_id IS NOT NULL
            AND open_target_type=target_type AND open_target_id=target_id)
        OR ((record_origin='LEGACY_UNTRUSTED' OR status IN ('RESOLVED','REJECTED'))
            AND open_target_type IS NULL AND open_target_id IS NULL)),
    ADD CONSTRAINT ck_report_reason_type CHECK(record_origin<>'MVP' OR
        (target_type IN ('CLAN_WEBSITE','POST') AND reason IN ('CONTENT_INACCURACY','PRIVACY_CONCERN','INAPPROPRIATE_CONTENT','OTHER'))
        OR (target_type='FAMILY_MEMBER' AND reason IN ('PROFILE_INACCURACY','DUPLICATE_PROFILE','PRIVACY_CONCERN','OTHER'))
        OR (target_type='FAMILY_RELATIONSHIP' AND reason IN ('RELATIONSHIP_INACCURACY','INVALID_RELATIONSHIP','PRIVACY_CONCERN','OTHER'))),
    ADD CONSTRAINT ck_report_live_shape CHECK(record_origin<>'MVP' OR (
        (live_clan_id IS NULL OR live_clan_id=clan_id)
        AND ((target_type='CLAN_WEBSITE' AND tree_id IS NULL AND website_scope_id IS NULL
                AND live_tree_id IS NULL AND live_post_id IS NULL AND live_member_id IS NULL AND live_relationship_id IS NULL
                AND (live_website_id IS NULL OR (live_clan_id IS NOT NULL AND live_website_id=target_id)))
            OR (target_type='POST' AND tree_id IS NULL AND website_scope_id IS NOT NULL AND website_scope_id>0
                AND live_tree_id IS NULL AND live_member_id IS NULL AND live_relationship_id IS NULL
                AND (live_website_id IS NULL OR (live_clan_id IS NOT NULL AND live_website_id=website_scope_id))
                AND (live_post_id IS NULL OR (live_website_id IS NOT NULL AND live_post_id=target_id)))
            OR (target_type='FAMILY_MEMBER' AND tree_id IS NOT NULL AND tree_id>0 AND website_scope_id IS NULL
                AND live_website_id IS NULL AND live_post_id IS NULL AND live_relationship_id IS NULL
                AND (live_tree_id IS NULL OR (live_clan_id IS NOT NULL AND live_tree_id=tree_id))
                AND (live_member_id IS NULL OR (live_tree_id IS NOT NULL AND live_member_id=target_id)))
            OR (target_type='FAMILY_RELATIONSHIP' AND tree_id IS NOT NULL AND tree_id>0 AND website_scope_id IS NULL
                AND live_website_id IS NULL AND live_post_id IS NULL AND live_member_id IS NULL
                AND (live_tree_id IS NULL OR (live_clan_id IS NOT NULL AND live_tree_id=tree_id))
                AND (live_relationship_id IS NULL OR (live_tree_id IS NOT NULL AND live_relationship_id=target_id)))))),
    ADD CONSTRAINT ck_report_outcome_state CHECK(record_origin<>'MVP' OR
        (status='PENDING' AND reviewer_id IS NULL AND review_started_at IS NULL AND outcome_code IS NULL)
        OR (status='REVIEWING' AND reviewer_id IS NOT NULL AND review_started_at IS NOT NULL AND outcome_code IS NULL)
        OR (status='RESOLVED' AND reviewer_id IS NOT NULL AND review_started_at IS NOT NULL AND outcome_code IS NOT NULL AND outcome_code='ACTION_VERIFIED')
        OR (status='REJECTED' AND reviewer_id IS NOT NULL AND review_started_at IS NOT NULL
            AND outcome_code IS NOT NULL AND outcome_code IN ('NOT_SUBSTANTIATED','NO_VIOLATION','INSUFFICIENT_INFORMATION')));

CREATE TABLE public.report_histories (
    id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    created_at timestamp without time zone NOT NULL,
    updated_at timestamp without time zone NOT NULL,
    report_id bigint NOT NULL,
    actor_id bigint NOT NULL,
    audit_id bigint NOT NULL,
    event_type varchar(32) NOT NULL,
    lifecycle_slot varchar(16),
    report_version bigint NOT NULL,
    occurred_at timestamptz NOT NULL,
    from_status varchar(255),
    to_status varchar(255) NOT NULL,
    owner_id bigint,
    observed_target_version bigint,
    provenance varchar(16) NOT NULL DEFAULT 'UNKNOWN',
    policy_version varchar(64),
    context_sealed boolean NOT NULL DEFAULT false,
    outcome_code varchar(32),
    reviewed_target_version bigint,
    current_target_version bigint,
    action_kind varchar(64),
    action_id bigint,
    remedial_actor_id bigint,
    action_before_version bigint,
    action_after_version bigint,
    note text,
    note_scrubbed_at timestamptz,
    CONSTRAINT fk_report_history_report FOREIGN KEY(report_id) REFERENCES public.reports(id),
    CONSTRAINT fk_report_history_actor FOREIGN KEY(actor_id) REFERENCES public.users(id),
    CONSTRAINT fk_report_history_owner FOREIGN KEY(owner_id) REFERENCES public.users(id),
    CONSTRAINT fk_report_history_remedial FOREIGN KEY(remedial_actor_id) REFERENCES public.users(id),
    CONSTRAINT fk_report_history_audit FOREIGN KEY(audit_id) REFERENCES public.audit_logs(id),
    CONSTRAINT uk_report_history_version UNIQUE(report_id,report_version),
    CONSTRAINT uk_report_history_slot UNIQUE(report_id,lifecycle_slot),
    CONSTRAINT uk_report_history_audit UNIQUE(audit_id),
    CONSTRAINT ck_report_context_shape CHECK(report_version>=0
        AND provenance IN ('UNKNOWN','SUFFICIENT')
        AND (provenance='UNKNOWN' OR (policy_version IS NOT NULL AND length(btrim(policy_version)) BETWEEN 1 AND 64))
        AND (observed_target_version IS NULL OR observed_target_version>=0)
        AND ((event_type='SUBMITTED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='SUBMIT' AND report_version=0
                AND from_status IS NULL AND to_status='PENDING' AND owner_id IS NOT NULL AND observed_target_version IS NOT NULL)
            OR (event_type='REVIEW_STARTED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='START'
                AND from_status IS NOT NULL AND from_status='PENDING' AND to_status='REVIEWING' AND owner_id IS NOT NULL
                AND observed_target_version IS NOT NULL AND provenance='SUFFICIENT')
            OR (event_type='CONCLUDED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='CONCLUDE'
                AND from_status IS NOT NULL AND from_status='REVIEWING' AND to_status IN ('RESOLVED','REJECTED') AND owner_id IS NOT NULL
                AND observed_target_version IS NOT NULL AND provenance='SUFFICIENT')
            OR (event_type='CONTENT_SCRUBBED' AND lifecycle_slot IS NULL AND from_status IS NOT NULL AND from_status=to_status
                AND to_status IN ('PENDING','REVIEWING','RESOLVED','REJECTED')))),
    CONSTRAINT ck_report_history_outcome CHECK(
        (event_type<>'CONCLUDED' AND outcome_code IS NULL AND reviewed_target_version IS NULL
            AND current_target_version IS NULL AND action_kind IS NULL AND action_id IS NULL
            AND remedial_actor_id IS NULL AND action_before_version IS NULL AND action_after_version IS NULL AND note IS NULL AND note_scrubbed_at IS NULL)
        OR (event_type='CONCLUDED' AND reviewed_target_version IS NOT NULL AND reviewed_target_version>=0
            AND current_target_version IS NOT NULL AND current_target_version>=reviewed_target_version
            AND ((note IS NOT NULL AND length(btrim(note)) BETWEEN 10 AND 2000 AND note_scrubbed_at IS NULL)
                OR (note IS NULL AND note_scrubbed_at IS NOT NULL))
            AND ((to_status='REJECTED' AND outcome_code IS NOT NULL
                    AND outcome_code IN ('NOT_SUBSTANTIATED','NO_VIOLATION','INSUFFICIENT_INFORMATION')
                    AND current_target_version=reviewed_target_version AND action_kind IS NULL AND action_id IS NULL
                    AND remedial_actor_id IS NULL AND action_before_version IS NULL AND action_after_version IS NULL)
                OR (to_status='RESOLVED' AND outcome_code IS NOT NULL AND outcome_code='ACTION_VERIFIED'
                    AND action_kind IS NOT NULL AND action_kind ~ '^[A-Z_]{1,64}$'
                    AND action_id IS NOT NULL AND action_id>0 AND remedial_actor_id IS NOT NULL
                    AND remedial_actor_id<>actor_id AND action_before_version IS NOT NULL
                    AND action_before_version=reviewed_target_version AND action_after_version IS NOT NULL
                    AND action_after_version=current_target_version AND action_after_version>action_before_version)))));

CREATE TABLE public.report_context_actors (
    id bigint GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    created_at timestamp without time zone NOT NULL,
    updated_at timestamp without time zone NOT NULL,
    history_id bigint NOT NULL,
    actor_id bigint NOT NULL,
    actor_kind varchar(32) NOT NULL,
    source_kind varchar(64),
    source_id bigint,
    source_version bigint,
    policy_version varchar(64),
    CONSTRAINT fk_report_context_history FOREIGN KEY(history_id) REFERENCES public.report_histories(id),
    CONSTRAINT fk_report_context_actor FOREIGN KEY(actor_id) REFERENCES public.users(id),
    CONSTRAINT uk_report_context_actor UNIQUE(history_id,actor_id,actor_kind),
    CONSTRAINT ck_report_actor_kind CHECK(actor_kind IN ('REPORTER','CONCERNED_OWNER','CREATOR','EDITOR','PUBLISHER','CONFIRMED_SUBJECT','REMEDIAL_ACTOR')),
    CONSTRAINT ck_report_actor_source CHECK(
        (source_kind IS NULL AND source_id IS NULL AND source_version IS NULL AND policy_version IS NULL)
        OR (source_kind IS NOT NULL AND source_kind ~ '^[A-Z_]{1,64}$' AND source_id IS NOT NULL AND source_id>0
            AND source_version IS NOT NULL AND source_version>=0 AND policy_version IS NOT NULL
            AND length(btrim(policy_version)) BETWEEN 1 AND 64)));

CREATE INDEX idx_report_own_queue ON public.reports(reporter_id,submitted_at DESC,id DESC);
CREATE INDEX idx_report_owner_queue ON public.reports(clan_id,status,submitted_at DESC,id DESC);
CREATE INDEX idx_report_live_website ON public.reports(live_clan_id,live_website_id);
CREATE INDEX idx_report_live_post ON public.reports(live_website_id,live_post_id);
CREATE INDEX idx_report_live_tree ON public.reports(live_clan_id,live_tree_id);
CREATE INDEX idx_report_live_member ON public.reports(live_tree_id,live_member_id);
CREATE INDEX idx_report_live_relationship ON public.reports(live_tree_id,live_relationship_id);
CREATE INDEX idx_report_reviewer ON public.reports(reviewer_id);
CREATE INDEX idx_report_history_order ON public.report_histories(report_id,id);
CREATE INDEX idx_report_history_actor ON public.report_histories(actor_id);
CREATE INDEX idx_report_history_owner ON public.report_histories(owner_id);
CREATE INDEX idx_report_history_remedial ON public.report_histories(remedial_actor_id);
CREATE INDEX idx_report_context_actor ON public.report_context_actors(actor_id);

CREATE FUNCTION public.report_guard_identity() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION 'Report removal requires a separately approved retention workflow'
            USING ERRCODE='23514',CONSTRAINT='tr_report_immutable_identity';
    END IF;
    IF TG_OP='INSERT' THEN
        IF NEW.record_origin='MVP' AND (NEW.status IS DISTINCT FROM 'PENDING' OR NEW.version<>0
            OR NEW.description_scrubbed_at IS NOT NULL OR NEW.live_clan_id IS NULL
            OR CASE NEW.target_type WHEN 'CLAN_WEBSITE' THEN NEW.live_website_id IS NULL
                WHEN 'POST' THEN NEW.live_website_id IS NULL OR NEW.live_post_id IS NULL
                WHEN 'FAMILY_MEMBER' THEN NEW.live_tree_id IS NULL OR NEW.live_member_id IS NULL
                WHEN 'FAMILY_RELATIONSHIP' THEN NEW.live_tree_id IS NULL OR NEW.live_relationship_id IS NULL
                ELSE true END) THEN
            RAISE EXCEPTION 'Report requires a live initial target and pending state'
                USING ERRCODE='23514',CONSTRAINT='tr_report_insert_guard';
        END IF;
        RETURN NEW;
    END IF;
    IF NEW.record_origin IS DISTINCT FROM OLD.record_origin THEN
        RAISE EXCEPTION 'Report origin is immutable' USING ERRCODE='23514',CONSTRAINT='tr_report_immutable_identity';
    END IF;
    IF OLD.record_origin='LEGACY_UNTRUSTED' THEN RETURN NEW; END IF;
    IF ROW(NEW.reporter_id,NEW.target_type,NEW.target_id,NEW.reason,NEW.clan_id,NEW.tree_id,NEW.website_scope_id,
            NEW.concerns_owner,NEW.submitted_at,NEW.request_id,NEW.request_fingerprint,NEW.fingerprint_version,NEW.fingerprint_key_id)
        IS DISTINCT FROM ROW(OLD.reporter_id,OLD.target_type,OLD.target_id,OLD.reason,OLD.clan_id,OLD.tree_id,OLD.website_scope_id,
            OLD.concerns_owner,OLD.submitted_at,OLD.request_id,OLD.request_fingerprint,OLD.fingerprint_version,OLD.fingerprint_key_id)
        OR (NEW.live_clan_id IS NOT NULL AND NEW.live_clan_id IS DISTINCT FROM OLD.live_clan_id)
        OR (NEW.live_tree_id IS NOT NULL AND NEW.live_tree_id IS DISTINCT FROM OLD.live_tree_id)
        OR (NEW.live_website_id IS NOT NULL AND NEW.live_website_id IS DISTINCT FROM OLD.live_website_id)
        OR (NEW.live_post_id IS NOT NULL AND NEW.live_post_id IS DISTINCT FROM OLD.live_post_id)
        OR (NEW.live_member_id IS NOT NULL AND NEW.live_member_id IS DISTINCT FROM OLD.live_member_id)
        OR (NEW.live_relationship_id IS NOT NULL AND NEW.live_relationship_id IS DISTINCT FROM OLD.live_relationship_id) THEN
        RAISE EXCEPTION 'Report identity cannot change or revive' USING ERRCODE='23514',CONSTRAINT='tr_report_immutable_identity';
    END IF;
    IF ROW(NEW.status,NEW.reviewer_id,NEW.review_started_at,NEW.outcome_code,NEW.description,NEW.description_scrubbed_at)
        IS DISTINCT FROM ROW(OLD.status,OLD.reviewer_id,OLD.review_started_at,OLD.outcome_code,OLD.description,OLD.description_scrubbed_at) THEN
        IF NEW.version::numeric<>OLD.version::numeric+1 OR NEW.changed_at<OLD.changed_at
            OR NOT ((OLD.status='PENDING' AND NEW.status='REVIEWING' AND NEW.description IS NOT DISTINCT FROM OLD.description
                    AND NEW.description_scrubbed_at IS NOT DISTINCT FROM OLD.description_scrubbed_at)
                OR (OLD.status='REVIEWING' AND NEW.status IN ('RESOLVED','REJECTED')
                    AND NEW.reviewer_id=OLD.reviewer_id AND NEW.review_started_at=OLD.review_started_at
                    AND NEW.description IS NOT DISTINCT FROM OLD.description
                    AND NEW.description_scrubbed_at IS NOT DISTINCT FROM OLD.description_scrubbed_at)
                OR (NEW.status=OLD.status AND NEW.reviewer_id IS NOT DISTINCT FROM OLD.reviewer_id
                    AND NEW.review_started_at IS NOT DISTINCT FROM OLD.review_started_at
                    AND NEW.outcome_code IS NOT DISTINCT FROM OLD.outcome_code AND NEW.description IS NULL
                    AND NEW.description_scrubbed_at IS NOT NULL
                    AND NEW.description_scrubbed_at IS DISTINCT FROM OLD.description_scrubbed_at)) THEN
            RAISE EXCEPTION 'Report command requires one valid version transition'
                USING ERRCODE='23514',CONSTRAINT='tr_report_immutable_identity';
        END IF;
    ELSIF NEW.version IS DISTINCT FROM OLD.version OR NEW.changed_at IS DISTINCT FROM OLD.changed_at THEN
        RAISE EXCEPTION 'Report version requires a command' USING ERRCODE='23514',CONSTRAINT='tr_report_immutable_identity';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER tr_report_insert_guard BEFORE INSERT ON public.reports
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_identity();
CREATE TRIGGER tr_report_immutable_identity BEFORE UPDATE OR DELETE ON public.reports
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_identity();

CREATE FUNCTION public.report_guard_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION 'Report history is retained' USING ERRCODE='23514',CONSTRAINT='tr_report_history_immutable';
    END IF;
    IF (to_jsonb(NEW)-ARRAY['context_sealed','note','note_scrubbed_at','updated_at'])
        IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['context_sealed','note','note_scrubbed_at','updated_at'])
        OR NOT ((NOT OLD.context_sealed AND NEW.context_sealed AND NEW.note IS NOT DISTINCT FROM OLD.note
                AND NEW.note_scrubbed_at IS NOT DISTINCT FROM OLD.note_scrubbed_at)
            OR (OLD.context_sealed AND NEW.context_sealed AND OLD.note IS NOT NULL AND NEW.note IS NULL
                AND OLD.note_scrubbed_at IS NULL AND NEW.note_scrubbed_at IS NOT NULL
                AND EXISTS(SELECT 1 FROM public.reports r WHERE r.id=NEW.report_id
                    AND r.description_scrubbed_at=NEW.note_scrubbed_at))) THEN
        RAISE EXCEPTION 'Report context is immutable after sealing'
            USING ERRCODE='23514',CONSTRAINT='tr_report_history_immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER tr_report_history_immutable BEFORE UPDATE OR DELETE ON public.report_histories
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_history();

CREATE FUNCTION public.report_guard_context_actor() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE sealed boolean;
BEGIN
    IF TG_OP<>'INSERT' THEN
        RAISE EXCEPTION 'Report context actors are immutable'
            USING ERRCODE='23514',CONSTRAINT='tr_report_actor_immutable';
    END IF;
    SELECT context_sealed INTO sealed FROM public.report_histories WHERE id=NEW.history_id FOR UPDATE;
    IF sealed OR (SELECT count(*) FROM public.report_context_actors WHERE history_id=NEW.history_id)>=256 THEN
        RAISE EXCEPTION 'Report context is sealed or at capacity'
            USING ERRCODE='23514',CONSTRAINT='tr_report_actor_capacity';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER tr_report_actor_capacity BEFORE INSERT ON public.report_context_actors
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_context_actor();
CREATE TRIGGER tr_report_actor_immutable BEFORE UPDATE OR DELETE ON public.report_context_actors
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_context_actor();

CREATE FUNCTION public.report_guard_audit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM public.report_histories WHERE audit_id=OLD.id) THEN
        RAISE EXCEPTION 'Referenced report audit is immutable'
            USING ERRCODE='23514',CONSTRAINT='tr_report_audit_immutable';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER tr_report_audit_immutable BEFORE UPDATE OR DELETE ON public.audit_logs
    FOR EACH ROW EXECUTE FUNCTION public.report_guard_audit();


-- Deferred validation observes the final transaction, not the half-built report/context.
CREATE FUNCTION public.report_validate_lifecycle() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    report_key bigint;
    r public.reports%ROWTYPE;
    submission public.report_histories%ROWTYPE;
    review public.report_histories%ROWTYPE;
    last_event public.report_histories%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME='reports' THEN report_key:=NEW.id;
    ELSIF TG_TABLE_NAME='report_histories' THEN report_key:=NEW.report_id;
    ELSE SELECT report_id INTO report_key FROM public.report_histories WHERE id=NEW.history_id; END IF;
    SELECT * INTO r FROM public.reports WHERE id=report_key FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF r.record_origin<>'MVP' THEN
        IF EXISTS(SELECT 1 FROM public.report_histories WHERE report_id=r.id) THEN
            RAISE EXCEPTION 'Legacy report cannot acquire trusted history'
                USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
        END IF;
        RETURN NULL;
    END IF;
    SELECT * INTO submission FROM public.report_histories WHERE report_id=r.id AND event_type='SUBMITTED';
    SELECT * INTO review FROM public.report_histories WHERE report_id=r.id AND event_type='REVIEW_STARTED';
    SELECT * INTO last_event FROM public.report_histories WHERE report_id=r.id ORDER BY report_version DESC LIMIT 1;
    IF submission.id IS NULL OR last_event.id IS NULL OR submission.actor_id<>r.reporter_id
        OR submission.occurred_at<>r.submitted_at OR last_event.report_version<>r.version
        OR last_event.to_status<>r.status OR last_event.occurred_at<>r.changed_at
        OR (SELECT count(*)::numeric FROM public.report_histories WHERE report_id=r.id)<>r.version::numeric+1
        OR EXISTS(SELECT 1 FROM public.report_histories h LEFT JOIN public.audit_logs a ON a.id=h.audit_id
            WHERE h.report_id=r.id AND (NOT h.context_sealed OR a.entity_type IS DISTINCT FROM 'REPORT'
                OR a.entity_id IS DISTINCT FROM r.id OR a.actor_id IS DISTINCT FROM h.actor_id
                OR a.action IS DISTINCT FROM 'REPORT_'||h.event_type
                OR a.details IS DISTINCT FROM '{"version":'||h.report_version||'}'))
        OR EXISTS(SELECT 1 FROM public.report_histories h WHERE h.report_id=r.id AND h.event_type<>'CONTENT_SCRUBBED'
            AND NOT EXISTS(SELECT 1 FROM public.report_context_actors c WHERE c.history_id=h.id
                AND c.actor_id=r.reporter_id AND c.actor_kind='REPORTER'))
        OR (r.concerns_owner AND NOT EXISTS(SELECT 1 FROM public.report_context_actors c
            WHERE c.history_id=submission.id AND c.actor_id=submission.owner_id AND c.actor_kind='CONCERNED_OWNER'))
        OR EXISTS(SELECT 1 FROM public.report_histories h LEFT JOIN public.report_histories p
            ON p.report_id=h.report_id AND p.report_version=h.report_version-1
            WHERE h.report_id=r.id AND h.report_version>0
                AND (h.from_status IS DISTINCT FROM p.to_status OR h.occurred_at<p.occurred_at))
        OR EXISTS(SELECT 1 FROM public.report_histories h WHERE h.report_id=r.id AND h.event_type='CONTENT_SCRUBBED'
            AND (r.description_scrubbed_at IS NULL OR h.occurred_at>r.description_scrubbed_at)) THEN
        RAISE EXCEPTION 'Report/history/audit/context transaction is incomplete'
            USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
    END IF;
    IF r.status<>'PENDING' AND (review.id IS NULL OR review.actor_id IS DISTINCT FROM r.reviewer_id
        OR review.owner_id IS DISTINCT FROM r.reviewer_id OR review.occurred_at IS DISTINCT FROM r.review_started_at
        OR submission.provenance<>'SUFFICIENT' OR review.provenance<>'SUFFICIENT'
        OR r.reviewer_id=r.reporter_id
        OR EXISTS(SELECT 1 FROM public.report_context_actors c JOIN public.report_histories h ON h.id=c.history_id
            WHERE h.report_id=r.id AND c.actor_id=r.reviewer_id)) THEN
        RAISE EXCEPTION 'Report reviewer context is inconsistent or conflicted'
            USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
    END IF;
    IF r.status IN ('RESOLVED','REJECTED') AND NOT EXISTS(
        SELECT 1 FROM public.report_histories h WHERE h.report_id=r.id AND h.event_type='CONCLUDED'
            AND h.actor_id=r.reviewer_id AND h.owner_id=r.reviewer_id AND h.to_status=r.status
            AND h.outcome_code=r.outcome_code AND h.reviewed_target_version=review.observed_target_version
            AND (r.status='REJECTED' OR EXISTS(SELECT 1 FROM public.report_context_actors c
                WHERE c.history_id=h.id AND c.actor_id=h.remedial_actor_id AND c.actor_kind='REMEDIAL_ACTOR'))) THEN
        RAISE EXCEPTION 'Report conclusion lacks its verified structural context'
            USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER ct_report_lifecycle_history AFTER INSERT OR UPDATE ON public.reports
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.report_validate_lifecycle();
CREATE CONSTRAINT TRIGGER ct_report_history_lifecycle AFTER INSERT OR UPDATE ON public.report_histories
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.report_validate_lifecycle();
CREATE CONSTRAINT TRIGGER ct_report_actor_lifecycle AFTER INSERT ON public.report_context_actors
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.report_validate_lifecycle();
