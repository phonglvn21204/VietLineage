-- Existing branch heads retain their title; management requires an explicit owner grant.
ALTER TABLE public.family_branches ADD COLUMN management_enabled boolean NOT NULL DEFAULT false;
ALTER TABLE public.events ADD COLUMN branch_id bigint CONSTRAINT fk_event_branch REFERENCES public.family_branches(id);
CREATE INDEX idx_events_branch_status ON public.events(branch_id,status,start_time,id);
CREATE INDEX idx_branch_head_management ON public.family_branches(head_user_id,management_enabled,status);

CREATE FUNCTION public.check_event_branch_scope() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='UPDATE' AND NEW.branch_id IS DISTINCT FROM OLD.branch_id THEN
        RAISE EXCEPTION 'Event branch is immutable' USING ERRCODE='23514', CONSTRAINT='ck_event_branch_immutable';
    END IF;
    IF NEW.branch_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM public.family_branches b JOIN public.family_trees t ON t.id=b.tree_id
        WHERE b.id=NEW.branch_id AND t.clan_id=NEW.clan_id
    ) THEN
        RAISE EXCEPTION 'Event branch must belong to the event clan' USING ERRCODE='23514', CONSTRAINT='ck_event_branch_clan';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER event_branch_scope_guard BEFORE INSERT OR UPDATE OF branch_id,clan_id ON public.events
    FOR EACH ROW EXECUTE FUNCTION public.check_event_branch_scope();

CREATE FUNCTION public.reset_branch_management_grant() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.head_user_id IS DISTINCT FROM OLD.head_user_id OR NEW.root_member_id IS DISTINCT FROM OLD.root_member_id
        OR NEW.status IS DISTINCT FROM OLD.status THEN
        NEW.management_enabled := false;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER branch_management_grant_reset BEFORE UPDATE ON public.family_branches
    FOR EACH ROW EXECUTE FUNCTION public.reset_branch_management_grant();

ALTER TABLE public.notification_rules ADD COLUMN dispatch_key varchar(100);
ALTER TABLE public.notification_rules ADD COLUMN dispatch_at timestamp with time zone;
ALTER TABLE public.notification_rules ADD COLUMN dispatch_event_version bigint;
ALTER TABLE public.notification_rules ADD CONSTRAINT uk_event_announcement_key UNIQUE(event_id,dispatch_key);
ALTER TABLE public.notification_rules ADD CONSTRAINT ck_event_announcement_metadata CHECK (
    (dispatch_key IS NULL AND dispatch_at IS NULL AND dispatch_event_version IS NULL)
    OR (dispatch_key IS NOT NULL AND length(dispatch_key) BETWEEN 8 AND 100 AND dispatch_at IS NOT NULL
        AND dispatch_event_version IS NOT NULL AND dispatch_event_version >= 0 AND channel='IN_APP')
);
