-- Keep the deferred history/audit checks; allow an authorized owner or clan manager
-- to review reports even when the reporter or a recorded subject is the reviewer.
ALTER TABLE public.report_histories DROP CONSTRAINT ck_report_context_shape;
ALTER TABLE public.report_histories ADD CONSTRAINT ck_report_context_shape CHECK(report_version>=0
    AND provenance IN ('UNKNOWN','SUFFICIENT')
    AND (provenance='UNKNOWN' OR (policy_version IS NOT NULL AND length(btrim(policy_version)) BETWEEN 1 AND 64))
    AND (observed_target_version IS NULL OR observed_target_version>=0)
    AND ((event_type='SUBMITTED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='SUBMIT' AND report_version=0
            AND from_status IS NULL AND to_status='PENDING' AND owner_id IS NOT NULL AND observed_target_version IS NOT NULL)
        OR (event_type='REVIEW_STARTED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='START'
            AND from_status IS NOT NULL AND from_status='PENDING' AND to_status='REVIEWING' AND owner_id IS NOT NULL
            AND observed_target_version IS NOT NULL)
        OR (event_type='CONCLUDED' AND lifecycle_slot IS NOT NULL AND lifecycle_slot='CONCLUDE'
            AND from_status IS NOT NULL AND from_status='REVIEWING' AND to_status IN ('RESOLVED','REJECTED') AND owner_id IS NOT NULL
            AND observed_target_version IS NOT NULL)
        OR (event_type='CONTENT_SCRUBBED' AND lifecycle_slot IS NULL AND from_status IS NOT NULL AND from_status=to_status
            AND to_status IN ('PENDING','REVIEWING','RESOLVED','REJECTED'))));

CREATE OR REPLACE FUNCTION public.report_validate_lifecycle() RETURNS trigger LANGUAGE plpgsql AS $$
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
        OR review.occurred_at IS DISTINCT FROM r.review_started_at) THEN
        RAISE EXCEPTION 'Report reviewer context is inconsistent'
            USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
    END IF;
    IF r.status IN ('RESOLVED','REJECTED') AND NOT EXISTS(
        SELECT 1 FROM public.report_histories h WHERE h.report_id=r.id AND h.event_type='CONCLUDED'
            AND h.actor_id=r.reviewer_id AND h.to_status=r.status
            AND h.outcome_code=r.outcome_code AND h.reviewed_target_version=review.observed_target_version
            AND (r.status='REJECTED' OR EXISTS(SELECT 1 FROM public.report_context_actors c
                WHERE c.history_id=h.id AND c.actor_id=h.remedial_actor_id AND c.actor_kind='REMEDIAL_ACTOR'))) THEN
        RAISE EXCEPTION 'Report conclusion lacks its verified structural context'
            USING ERRCODE='23514',CONSTRAINT='ct_report_lifecycle_history';
    END IF;
    RETURN NULL;
END $$;
