ALTER TABLE public.clans ADD COLUMN ownership_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.family_branches ADD COLUMN head_user_id BIGINT REFERENCES public.users(id);
ALTER TABLE public.family_branches ADD COLUMN leadership_version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE public.succession_plans (
    id BIGSERIAL PRIMARY KEY, version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    clan_id BIGINT NOT NULL REFERENCES public.clans(id), branch_id BIGINT REFERENCES public.family_branches(id),
    scope_key VARCHAR(80) NOT NULL, holder_user_id BIGINT NOT NULL REFERENCES public.users(id), holder_version BIGINT NOT NULL,
    revision BIGINT NOT NULL CHECK (revision > 0), primary_user_id BIGINT NOT NULL REFERENCES public.users(id),
    backup_user_id BIGINT REFERENCES public.users(id), primary_accepted_revision BIGINT, backup_accepted_revision BIGINT,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (clan_id, scope_key), CHECK (holder_user_id <> primary_user_id),
    CHECK (backup_user_id IS NULL OR backup_user_id NOT IN (holder_user_id, primary_user_id)),
    CHECK (primary_accepted_revision IS NULL OR primary_accepted_revision = revision),
    CHECK (backup_accepted_revision IS NULL OR (backup_user_id IS NOT NULL AND backup_accepted_revision = revision)),
    CHECK (scope_key = CASE WHEN branch_id IS NULL THEN 'CLAN_OWNER' ELSE 'BRANCH_HEAD:' || branch_id::text END)
);

CREATE TABLE public.succession_requests (
    id BIGSERIAL PRIMARY KEY, version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    clan_id BIGINT NOT NULL REFERENCES public.clans(id), branch_id BIGINT REFERENCES public.family_branches(id),
    scope_key VARCHAR(80) NOT NULL, owner_user_id BIGINT NOT NULL REFERENCES public.users(id), owner_version BIGINT NOT NULL,
    holder_user_id BIGINT NOT NULL REFERENCES public.users(id), holder_version BIGINT NOT NULL,
    candidate_user_id BIGINT NOT NULL REFERENCES public.users(id), requester_user_id BIGINT NOT NULL REFERENCES public.users(id),
    plan_id BIGINT REFERENCES public.succession_plans(id), plan_version BIGINT,
    backup_candidate BOOLEAN NOT NULL DEFAULT FALSE, revision BIGINT NOT NULL CHECK (revision > 0),
    candidate_accepted_revision BIGINT, status VARCHAR(32) NOT NULL,
    trigger_type VARCHAR(32) NOT NULL CHECK (trigger_type IN ('DEATH','INCAPACITY','UNREACHABLE','OTHER')),
    description VARCHAR(4000) NOT NULL, window_ends_at TIMESTAMPTZ, window_council_key VARCHAR(64), completed_at TIMESTAMPTZ,
    CHECK (candidate_user_id <> holder_user_id),
    CHECK ((plan_id IS NULL) = (plan_version IS NULL)),
    CHECK (NOT backup_candidate OR plan_id IS NOT NULL),
    CHECK (candidate_accepted_revision IS NULL OR candidate_accepted_revision = revision),
    CHECK (status IN ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED','REJECTED','COMPLETED','CANCELLED','INVALIDATED')),
    CHECK (status <> 'OBJECTION_WINDOW' OR (window_ends_at IS NOT NULL AND window_council_key IS NOT NULL)),
    CHECK (status <> 'COMPLETED' OR completed_at IS NOT NULL),
    CHECK (scope_key = CASE WHEN branch_id IS NULL THEN 'CLAN_OWNER' ELSE 'BRANCH_HEAD:' || branch_id::text END)
);
CREATE UNIQUE INDEX uq_succession_open_scope ON public.succession_requests(clan_id,scope_key)
    WHERE status IN ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED');
CREATE INDEX ix_succession_clan ON public.succession_requests(clan_id,id);

CREATE TABLE public.succession_statements (
    id BIGSERIAL PRIMARY KEY, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id BIGINT NOT NULL REFERENCES public.succession_requests(id), revision BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL REFERENCES public.users(id), kind VARCHAR(32) NOT NULL,
    evidence_verified BOOLEAN NOT NULL DEFAULT FALSE, backup_verified BOOLEAN NOT NULL DEFAULT FALSE,
    authority_key VARCHAR(64), reason VARCHAR(2000),
    CHECK (kind IN ('AMEND','CANDIDATE_ACCEPT','CONFIRM','REJECT','OBJECTION','RESOLVE','CANCEL','COMPLETE'))
);
CREATE INDEX ix_succession_statement_request ON public.succession_statements(request_id,id);

CREATE TABLE public.succession_evidence (
    id BIGSERIAL PRIMARY KEY, version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id BIGINT NOT NULL REFERENCES public.succession_requests(id), uploader_user_id BIGINT NOT NULL REFERENCES public.users(id),
    request_revision BIGINT NOT NULL, content_type VARCHAR(100) NOT NULL, size_bytes BIGINT NOT NULL,
    pending_key VARCHAR(512) NOT NULL UNIQUE, sealed_key VARCHAR(512) UNIQUE, state VARCHAR(16) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    CHECK (content_type IN ('image/jpeg','image/png','application/pdf')),
    CHECK (size_bytes BETWEEN 1 AND 10485760), CHECK (state IN ('PENDING','READY')),
    CHECK ((state = 'READY') = (sealed_key IS NOT NULL))
);
CREATE INDEX ix_succession_evidence_request ON public.succession_evidence(request_id,id);

CREATE TABLE public.succession_notices (
    id BIGSERIAL PRIMARY KEY, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    clan_id BIGINT NOT NULL REFERENCES public.clans(id), recipient_user_id BIGINT NOT NULL REFERENCES public.users(id),
    reference_type VARCHAR(16) NOT NULL CHECK (reference_type IN ('PLAN','REQUEST','BRANCH')),
    reference_id BIGINT NOT NULL, notification_id BIGINT NOT NULL UNIQUE REFERENCES public.notifications(id),
    source_key VARCHAR(200) NOT NULL UNIQUE
);
CREATE INDEX ix_succession_notice_inbox ON public.succession_notices(recipient_user_id,clan_id,id);

CREATE FUNCTION public.succession_scope_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.branch_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM public.family_branches b JOIN public.family_trees t ON t.id=b.tree_id
        WHERE b.id=NEW.branch_id AND t.clan_id=NEW.clan_id
    ) THEN RAISE EXCEPTION 'Invalid succession branch scope' USING ERRCODE='23514'; END IF;
    IF TG_TABLE_NAME='succession_requests' THEN
        IF NEW.plan_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM public.succession_plans p
            WHERE p.id=NEW.plan_id AND p.clan_id=NEW.clan_id AND p.scope_key=NEW.scope_key
        ) THEN RAISE EXCEPTION 'Invalid succession plan scope' USING ERRCODE='23514'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER succession_plan_scope BEFORE INSERT OR UPDATE ON public.succession_plans
    FOR EACH ROW EXECUTE FUNCTION public.succession_scope_guard();
CREATE TRIGGER succession_request_scope BEFORE INSERT OR UPDATE ON public.succession_requests
    FOR EACH ROW EXECUTE FUNCTION public.succession_scope_guard();

-- Monotonic epochs also detect an owner/head changed away and later restored.
CREATE FUNCTION public.succession_owner_epoch() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.owner_id IS DISTINCT FROM OLD.owner_id THEN NEW.ownership_version := OLD.ownership_version + 1; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER succession_owner_epoch BEFORE UPDATE ON public.clans
    FOR EACH ROW EXECUTE FUNCTION public.succession_owner_epoch();
CREATE FUNCTION public.succession_head_epoch() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.head_user_id IS DISTINCT FROM OLD.head_user_id THEN NEW.leadership_version := OLD.leadership_version + 1; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER succession_head_epoch BEFORE UPDATE ON public.family_branches
    FOR EACH ROW EXECUTE FUNCTION public.succession_head_epoch();

CREATE FUNCTION public.succession_completion_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status <> 'COMPLETED' THEN RETURN NEW; END IF;
    IF TG_OP='UPDATE' AND OLD.status='COMPLETED' THEN RETURN NEW; END IF;
    IF NEW.branch_id IS NULL THEN
        IF NOT EXISTS (SELECT 1 FROM public.clans c WHERE c.id=NEW.clan_id AND c.owner_id=NEW.candidate_user_id)
          OR (SELECT count(*) FROM public.clan_memberships m JOIN public.clan_roles r ON r.id=m.role_id
              WHERE m.clan_id=NEW.clan_id AND r.code='CLAN_ADMINISTRATOR') <> 1
          OR NOT EXISTS (SELECT 1 FROM public.clan_memberships m JOIN public.clan_roles r ON r.id=m.role_id
              WHERE m.clan_id=NEW.clan_id AND m.user_id=NEW.candidate_user_id AND m.status='ACTIVE'
              AND r.clan_id=NEW.clan_id AND r.code='CLAN_ADMINISTRATOR')
        THEN RAISE EXCEPTION 'Succession owner and role must transfer atomically' USING ERRCODE='23514'; END IF;
    ELSIF NOT EXISTS (SELECT 1 FROM public.family_branches b
                      WHERE b.id=NEW.branch_id AND b.head_user_id=NEW.candidate_user_id) THEN
        RAISE EXCEPTION 'Succession head must transfer atomically' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE CONSTRAINT TRIGGER succession_completion_guard AFTER INSERT OR UPDATE ON public.succession_requests
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.succession_completion_guard();
