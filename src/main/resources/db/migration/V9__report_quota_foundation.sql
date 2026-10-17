-- Test-only quota infrastructure. CLOSED does not grant intake or runtime authority.
CREATE TABLE public.report_quota_states (
    id smallint CONSTRAINT pk_report_quota_state PRIMARY KEY,
    mode varchar(16) NOT NULL DEFAULT 'CLOSED',
    scope_epoch uuid NOT NULL DEFAULT gen_random_uuid(),
    profile_id varchar(64),
    profile_fingerprint varchar(64),
    initialized_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    last_observed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    coverage_started_at timestamptz,
    CONSTRAINT ck_report_quota_state_singleton CHECK (id=1),
    CONSTRAINT ck_report_quota_state_profile CHECK (
        (mode='CLOSED' AND (profile_id IS NULL AND profile_fingerprint IS NULL
            OR profile_id IS NOT NULL AND profile_fingerprint IS NOT NULL AND profile_id ~ '^[A-Za-z0-9_-]{1,64}$' AND profile_fingerprint ~ '^[a-f0-9]{64}$'))
        OR (mode='TEST_ONLY' AND profile_id IS NOT NULL AND profile_fingerprint IS NOT NULL
            AND profile_id ~ '^[A-Za-z0-9_-]{1,64}$' AND profile_fingerprint ~ '^[a-f0-9]{64}$'
            AND coverage_started_at IS NOT NULL)),
    CONSTRAINT ck_report_quota_state_clock CHECK (last_observed_at>=initialized_at
        AND (coverage_started_at IS NULL OR coverage_started_at BETWEEN initialized_at AND last_observed_at))
);
INSERT INTO public.report_quota_states(id) VALUES (1);

CREATE TABLE public.report_quota_buckets (
    kind varchar(16) NOT NULL,
    subject_id bigint NOT NULL,
    store_id smallint NOT NULL DEFAULT 1,
    credit_units bigint NOT NULL,
    refilled_at timestamptz NOT NULL,
    last_attempt_at timestamptz NOT NULL,
    CONSTRAINT pk_report_quota_bucket PRIMARY KEY(kind,subject_id),
    CONSTRAINT fk_report_quota_bucket_store FOREIGN KEY(store_id) REFERENCES public.report_quota_states(id),
    CONSTRAINT ck_report_quota_bucket_subject CHECK (
        (kind IN ('GLOBAL','LOOPBACK_PEER') AND subject_id=0)
        OR (kind IN ('USER_READ','USER_WRITE') AND subject_id>0)),
    CONSTRAINT ck_report_quota_bucket_credit CHECK (credit_units>=0 AND credit_units<=CASE kind
        WHEN 'GLOBAL' THEN 3600000000 WHEN 'LOOPBACK_PEER' THEN 1800000000
        WHEN 'USER_READ' THEN 600000000 WHEN 'USER_WRITE' THEN 300000000 ELSE -1 END),
    CONSTRAINT ck_report_quota_bucket_clock CHECK (refilled_at<=last_attempt_at)
);
CREATE INDEX idx_report_quota_bucket_expiry ON public.report_quota_buckets(last_attempt_at,kind,subject_id);

CREATE TABLE public.report_quota_charges (
    report_id bigint CONSTRAINT pk_report_quota_charge PRIMARY KEY,
    store_id smallint NOT NULL DEFAULT 1,
    actor_id bigint NOT NULL,
    clan_id bigint NOT NULL,
    admitted_at timestamptz NOT NULL,
    CONSTRAINT fk_report_quota_charge_store FOREIGN KEY(store_id) REFERENCES public.report_quota_states(id),
    CONSTRAINT fk_report_quota_charge_report FOREIGN KEY(report_id) REFERENCES public.reports(id),
    CONSTRAINT ck_report_quota_charge_subject CHECK (actor_id>0 AND clan_id>0)
);
CREATE INDEX idx_report_quota_charge_actor_clan ON public.report_quota_charges(actor_id,clan_id,admitted_at,report_id);
CREATE INDEX idx_report_quota_charge_actor ON public.report_quota_charges(actor_id,admitted_at,report_id);
CREATE INDEX idx_report_quota_charge_clan ON public.report_quota_charges(clan_id,admitted_at,report_id);
CREATE INDEX idx_report_quota_charge_expiry ON public.report_quota_charges(admitted_at,report_id);

CREATE TABLE public.report_quota_permits (
    permit_id uuid CONSTRAINT pk_report_quota_permit PRIMARY KEY,
    instance_id uuid NOT NULL,
    store_id smallint NOT NULL DEFAULT 1,
    actor_id bigint,
    admitted_at timestamptz NOT NULL,
    route_group varchar(8) NOT NULL,
    CONSTRAINT fk_report_quota_permit_store FOREIGN KEY(store_id) REFERENCES public.report_quota_states(id),
    CONSTRAINT ck_report_quota_permit_subject CHECK (actor_id IS NULL OR actor_id>0),
    CONSTRAINT ck_report_quota_permit_route CHECK (route_group IN ('READ','WRITE'))
);
CREATE INDEX idx_report_quota_permit_actor ON public.report_quota_permits(actor_id,permit_id);
CREATE INDEX idx_report_quota_open ON public.reports(reporter_id,clan_id,id)
    WHERE record_origin='MVP' AND status IN ('PENDING','REVIEWING');

-- Statement locks precede child row locks, including direct DML and expiry deletes.
CREATE FUNCTION public.report_quota_lock() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE observed timestamptz; sampled timestamptz;
BEGIN
    IF TG_OP='TRUNCATE' THEN
        RAISE EXCEPTION 'Quota stores cannot be truncated' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_retained';
    END IF;
    SELECT last_observed_at INTO observed FROM public.report_quota_states WHERE id=1 FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Quota singleton missing' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_state_required';
    END IF;
    IF TG_TABLE_NAME<>'report_quota_states' THEN
        sampled:=clock_timestamp();
        IF sampled<observed THEN
            RAISE EXCEPTION 'Quota clock moved backwards' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_clock';
        END IF;
        UPDATE public.report_quota_states SET last_observed_at=sampled WHERE id=1;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER tr_report_quota_state_lock BEFORE INSERT OR UPDATE OR DELETE OR TRUNCATE ON public.report_quota_states
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_lock();
CREATE TRIGGER tr_report_quota_bucket_lock BEFORE INSERT OR UPDATE OR DELETE OR TRUNCATE ON public.report_quota_buckets
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_lock();
CREATE TRIGGER tr_report_quota_charge_lock BEFORE INSERT OR UPDATE OR DELETE OR TRUNCATE ON public.report_quota_charges
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_lock();
CREATE TRIGGER tr_report_quota_permit_lock BEFORE INSERT OR UPDATE OR DELETE OR TRUNCATE ON public.report_quota_permits
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_lock();

CREATE FUNCTION public.report_quota_guard_state() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION 'Quota scope is retained' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_state_identity';
    END IF;
    IF ROW(NEW.id,NEW.scope_epoch,NEW.initialized_at) IS DISTINCT FROM ROW(OLD.id,OLD.scope_epoch,OLD.initialized_at)
        OR NEW.last_observed_at<OLD.last_observed_at
        OR (OLD.coverage_started_at IS NOT NULL AND NEW.coverage_started_at IS DISTINCT FROM OLD.coverage_started_at) THEN
        RAISE EXCEPTION 'Quota scope cannot reset' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_state_identity';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER tr_report_quota_state_identity BEFORE UPDATE OR DELETE ON public.report_quota_states
    FOR EACH ROW EXECUTE FUNCTION public.report_quota_guard_state();

CREATE FUNCTION public.report_quota_guard_child() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE inventory bigint; observed timestamptz;
BEGIN
    SELECT last_observed_at INTO observed FROM public.report_quota_states WHERE id=1;
    IF TG_TABLE_NAME='report_quota_buckets' THEN
        IF TG_OP='UPDATE' AND ROW(NEW.kind,NEW.subject_id,NEW.store_id) IS DISTINCT FROM ROW(OLD.kind,OLD.subject_id,OLD.store_id) THEN
            RAISE EXCEPTION 'Quota bucket identity is immutable' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_bucket_identity';
        ELSIF TG_OP='UPDATE' AND (NEW.refilled_at<OLD.refilled_at OR NEW.last_attempt_at<OLD.last_attempt_at) THEN
            RAISE EXCEPTION 'Quota bucket clock cannot reset' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_bucket_identity';
        ELSIF TG_OP='DELETE' THEN
            IF OLD.last_attempt_at>observed-interval '48 hours'
                OR EXISTS(SELECT 1 FROM public.report_quota_permits WHERE actor_id=OLD.subject_id OR OLD.subject_id=0) THEN
                RAISE EXCEPTION 'Quota bucket still live' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_bucket_live';
            END IF;
        END IF;
    ELSIF TG_TABLE_NAME='report_quota_charges' THEN
        IF TG_OP='UPDATE' THEN
            RAISE EXCEPTION 'Quota charge is immutable' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_charge_immutable';
        ELSIF TG_OP='DELETE' AND OLD.admitted_at>observed-interval '48 hours' THEN
            RAISE EXCEPTION 'Quota charge still live' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_charge_live';
        END IF;
    ELSE
        IF TG_OP='INSERT' THEN
            SELECT count(*) INTO inventory FROM (SELECT 1 FROM public.report_quota_permits LIMIT 17) q;
            IF inventory>=16 THEN
                RAISE EXCEPTION 'Quota permit capacity' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_capacity';
            END IF;
        ELSIF TG_OP='UPDATE' THEN
            IF (to_jsonb(NEW)-'actor_id') IS DISTINCT FROM (to_jsonb(OLD)-'actor_id')
                OR OLD.actor_id IS NOT NULL OR NEW.actor_id IS NULL THEN
                RAISE EXCEPTION 'Quota permit may bind once' USING ERRCODE='23514',CONSTRAINT='tr_report_quota_permit_identity';
            END IF;
        END IF;
        IF TG_OP<>'DELETE' AND NEW.actor_id IS NOT NULL THEN
            SELECT count(*) INTO inventory FROM (SELECT 1 FROM public.report_quota_permits
                WHERE actor_id=NEW.actor_id AND permit_id<>NEW.permit_id LIMIT 5) q;
            IF inventory>=4 THEN
                RAISE EXCEPTION 'Quota actor permit capacity' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_capacity';
            END IF;
        END IF;
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER tr_report_quota_bucket_guard BEFORE INSERT OR UPDATE OR DELETE ON public.report_quota_buckets
    FOR EACH ROW EXECUTE FUNCTION public.report_quota_guard_child();
CREATE TRIGGER tr_report_quota_charge_guard BEFORE INSERT OR UPDATE OR DELETE ON public.report_quota_charges
    FOR EACH ROW EXECUTE FUNCTION public.report_quota_guard_child();
CREATE TRIGGER tr_report_quota_permit_guard BEFORE INSERT OR UPDATE OR DELETE ON public.report_quota_permits
    FOR EACH ROW EXECUTE FUNCTION public.report_quota_guard_child();

CREATE FUNCTION public.report_quota_validate_charge() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM public.reports r WHERE r.id=NEW.report_id AND r.record_origin='MVP'
        AND r.reporter_id=NEW.actor_id AND r.clan_id=NEW.clan_id)
        OR NOT EXISTS(SELECT 1 FROM public.report_quota_states s WHERE s.id=NEW.store_id
            AND NEW.admitted_at BETWEEN s.initialized_at AND s.last_observed_at) THEN
        RAISE EXCEPTION 'Quota charge scope mismatch' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_charge_scope';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_report_quota_charge_scope AFTER INSERT ON public.report_quota_charges
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.report_quota_validate_charge();

CREATE FUNCTION public.report_quota_require_charge() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.record_origin='MVP' AND NOT EXISTS(SELECT 1 FROM public.report_quota_charges WHERE report_id=NEW.id) THEN
        RAISE EXCEPTION 'New Report requires its quota charge' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_charge_required';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_report_quota_charge_required AFTER INSERT ON public.reports
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.report_quota_require_charge();

-- Count once per statement, not once per row in a bulk insert; the singleton is still held.
CREATE FUNCTION public.report_quota_validate_capacity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE inventory bigint;
BEGIN
    IF TG_TABLE_NAME='report_quota_buckets' THEN
        SELECT count(*) INTO inventory FROM (SELECT 1 FROM public.report_quota_buckets LIMIT 20001) q;
        IF inventory>20000 THEN
            RAISE EXCEPTION 'Quota bucket capacity' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_capacity';
        END IF;
    ELSE
        SELECT count(*) INTO inventory FROM (SELECT 1 FROM public.report_quota_charges LIMIT 100001) q;
        IF inventory>100000 THEN
            RAISE EXCEPTION 'Quota charge capacity' USING ERRCODE='23514',CONSTRAINT='ct_report_quota_capacity';
        END IF;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER tr_report_quota_bucket_capacity AFTER INSERT ON public.report_quota_buckets
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_validate_capacity();
CREATE TRIGGER tr_report_quota_charge_capacity AFTER INSERT ON public.report_quota_charges
    FOR EACH STATEMENT EXECUTE FUNCTION public.report_quota_validate_capacity();
