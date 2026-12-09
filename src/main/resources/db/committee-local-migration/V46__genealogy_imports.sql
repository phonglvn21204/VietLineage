ALTER TABLE public.family_members ADD COLUMN imported_to_tree_id BIGINT REFERENCES public.family_trees(id);

CREATE TABLE public.genealogy_imports (
    id BIGSERIAL PRIMARY KEY, version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    source_clan_id BIGINT NOT NULL REFERENCES public.clans(id), target_clan_id BIGINT NOT NULL REFERENCES public.clans(id),
    source_tree_id BIGINT NOT NULL REFERENCES public.family_trees(id), source_branch_id BIGINT REFERENCES public.family_branches(id),
    target_tree_id BIGINT REFERENCES public.family_trees(id), source_owner_id BIGINT NOT NULL REFERENCES public.users(id),
    target_owner_id BIGINT NOT NULL REFERENCES public.users(id), source_owner_epoch BIGINT NOT NULL, target_owner_epoch BIGINT NOT NULL,
    status VARCHAR(255) NOT NULL CHECK(status IN ('INVITED','REVIEW','COMPLETED','CANCELLED')),
    source_disclosure_json TEXT NOT NULL, target_disclosure_json TEXT, plan_json TEXT, preview_hash VARCHAR(255),
    source_confirmation VARCHAR(255), target_confirmation VARCHAR(255), result_json TEXT,
    CHECK(source_clan_id <> target_clan_id),
    CHECK(status <> 'COMPLETED' OR (preview_hash IS NOT NULL AND source_confirmation IS NOT NULL AND target_confirmation IS NOT NULL
        AND source_confirmation=preview_hash AND target_confirmation=preview_hash AND result_json IS NOT NULL))
);
CREATE INDEX ix_genealogy_import_source ON public.genealogy_imports(source_clan_id,id);
CREATE INDEX ix_genealogy_import_target ON public.genealogy_imports(target_clan_id,id);

CREATE TABLE public.genealogy_import_mappings (
    id BIGSERIAL PRIMARY KEY, version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    import_id BIGINT NOT NULL REFERENCES public.genealogy_imports(id), kind VARCHAR(255) NOT NULL,
    source_id BIGINT NOT NULL, target_id BIGINT NOT NULL, source_version BIGINT NOT NULL, provenance_json TEXT NOT NULL,
    UNIQUE(import_id,kind,source_id), CHECK(kind IN ('MEMBER','RELATIONSHIP','BRANCH','EVIDENCE','ORDER','NAME'))
);
CREATE UNIQUE INDEX uq_genealogy_member_export ON public.genealogy_import_mappings(source_id) WHERE kind='MEMBER';

CREATE FUNCTION public.genealogy_import_scope_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM public.family_trees t WHERE t.id=NEW.source_tree_id AND t.clan_id=NEW.source_clan_id)
      OR (NEW.target_tree_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM public.family_trees t WHERE t.id=NEW.target_tree_id AND t.clan_id=NEW.target_clan_id))
      OR (NEW.source_branch_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM public.family_branches b WHERE b.id=NEW.source_branch_id AND b.tree_id=NEW.source_tree_id))
    THEN RAISE EXCEPTION 'Invalid genealogy import scope' USING ERRCODE='23514'; END IF;
    IF TG_OP='UPDATE' AND OLD.status IN ('COMPLETED','CANCELLED') AND to_jsonb(NEW) IS DISTINCT FROM to_jsonb(OLD) THEN
        RAISE EXCEPTION 'Terminal genealogy import is immutable' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER genealogy_import_scope BEFORE INSERT OR UPDATE ON public.genealogy_imports
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_scope_guard();

CREATE FUNCTION public.genealogy_import_completion_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status <> 'COMPLETED' THEN RETURN NEW; END IF;
    IF NOT EXISTS(SELECT 1 FROM public.clans c WHERE c.id=NEW.source_clan_id AND c.owner_id=NEW.source_owner_id AND c.ownership_version=NEW.source_owner_epoch)
       OR NOT EXISTS(SELECT 1 FROM public.clans c WHERE c.id=NEW.target_clan_id AND c.owner_id=NEW.target_owner_id AND c.ownership_version=NEW.target_owner_epoch)
       OR NOT EXISTS(SELECT 1 FROM public.genealogy_import_mappings m WHERE m.import_id=NEW.id AND m.kind='MEMBER')
       OR EXISTS(SELECT 1 FROM public.genealogy_import_mappings m
                 LEFT JOIN public.family_members s ON s.id=m.source_id LEFT JOIN public.family_members t ON t.id=m.target_id
                 WHERE m.import_id=NEW.id AND m.kind='MEMBER' AND
                    (s.id IS NULL OR t.id IS NULL OR s.family_tree_id<>NEW.source_tree_id OR t.family_tree_id<>NEW.target_tree_id
                     OR NOT s.archived OR s.imported_to_tree_id IS DISTINCT FROM NEW.target_tree_id))
    THEN RAISE EXCEPTION 'Genealogy import must complete atomically with mappings and source history' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE CONSTRAINT TRIGGER genealogy_import_completion AFTER INSERT OR UPDATE ON public.genealogy_imports
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_completion_guard();

CREATE FUNCTION public.genealogy_import_history_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.imported_to_tree_id IS NULL THEN RETURN NEW; END IF;
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Imported source history cannot be deleted' USING ERRCODE='23514'; END IF;
    IF NEW.imported_to_tree_id IS DISTINCT FROM OLD.imported_to_tree_id OR NOT NEW.archived THEN
        RAISE EXCEPTION 'Imported source history cannot be restored' USING ERRCODE='23514';
    END IF;
    -- The existing, authorized privacy workflow may redact retained historical identifiers.
    IF NOT (NEW.erasure_pending OR NEW.direct_identifiers_removed) THEN
        RAISE EXCEPTION 'Imported source history is read only' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER genealogy_import_history BEFORE UPDATE OR DELETE ON public.family_members
    FOR EACH ROW WHEN (OLD.imported_to_tree_id IS NOT NULL) EXECUTE FUNCTION public.genealogy_import_history_guard();

CREATE FUNCTION public.genealogy_import_member_transfer_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.imported_to_tree_id IS NOT NULL AND OLD.imported_to_tree_id IS NULL AND NOT EXISTS(
        SELECT 1 FROM public.genealogy_import_mappings m JOIN public.genealogy_imports i ON i.id=m.import_id
        WHERE m.kind='MEMBER' AND m.source_id=NEW.id AND i.status='COMPLETED' AND i.target_tree_id=NEW.imported_to_tree_id
    ) THEN RAISE EXCEPTION 'Imported source requires a completed import' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE CONSTRAINT TRIGGER genealogy_import_member_transfer AFTER UPDATE ON public.family_members
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_member_transfer_guard();

CREATE FUNCTION public.genealogy_import_reference_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE data JSONB; field TEXT; member BIGINT; snapshots JSONB[];
BEGIN
    IF TG_OP='DELETE' THEN snapshots=ARRAY[to_jsonb(OLD)];
    ELSIF TG_OP='UPDATE' THEN snapshots=ARRAY[to_jsonb(OLD),to_jsonb(NEW)];
    ELSE snapshots=ARRAY[to_jsonb(NEW)]; END IF;
    FOREACH data IN ARRAY snapshots LOOP
    FOREACH field IN ARRAY TG_ARGV LOOP
        member=(data->>field)::BIGINT;
        IF member IS NOT NULL AND EXISTS(SELECT 1 FROM public.family_members m WHERE m.id=member
            AND m.imported_to_tree_id IS NOT NULL AND NOT m.erasure_pending AND NOT m.direct_identifiers_removed) THEN
            IF TG_TABLE_NAME='member_account_links' AND TG_OP='UPDATE' AND to_jsonb(NEW)->>'status'='REVOKED'
               AND to_jsonb(NEW)->>'member_id'=to_jsonb(OLD)->>'member_id' THEN CONTINUE; END IF;
            IF TG_TABLE_NAME='family_branches' AND TG_OP='UPDATE' AND to_jsonb(NEW)->>'status'='ARCHIVED'
               AND (to_jsonb(NEW)-ARRAY['status','version','updated_at'])=(to_jsonb(OLD)-ARRAY['status','version','updated_at']) THEN CONTINUE; END IF;
            RAISE EXCEPTION 'Genealogy reference targets imported source history' USING ERRCODE='23514';
        END IF;
    END LOOP;
    END LOOP;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER genealogy_import_names BEFORE INSERT OR UPDATE OR DELETE ON public.member_names
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('member_id');
CREATE TRIGGER genealogy_import_media BEFORE INSERT OR UPDATE OR DELETE ON public.family_member_media
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('family_member_id');
CREATE TRIGGER genealogy_import_evidence BEFORE INSERT OR UPDATE OR DELETE ON public.source_evidences
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('family_member_id');
CREATE TRIGGER genealogy_import_relations BEFORE INSERT OR UPDATE OR DELETE ON public.family_relationships
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('from_member_id','to_member_id');
CREATE TRIGGER genealogy_import_orders BEFORE INSERT OR UPDATE OR DELETE ON public.sibling_order_assertions
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('parent_id','older_member_id','younger_member_id');
CREATE TRIGGER genealogy_import_branches BEFORE INSERT OR UPDATE OR DELETE ON public.family_branches
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('root_member_id');
CREATE TRIGGER genealogy_import_accounts BEFORE INSERT OR UPDATE ON public.member_account_links
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('member_id');
CREATE TRIGGER genealogy_import_proposals BEFORE INSERT OR UPDATE ON public.change_proposals
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_reference_guard('subject_member_id','other_member_id');

CREATE FUNCTION public.genealogy_import_mapping_history_guard() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM public.genealogy_imports WHERE id=OLD.import_id AND status='COMPLETED') THEN
        RAISE EXCEPTION 'Completed genealogy import mappings are immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER genealogy_import_mapping_history BEFORE UPDATE OR DELETE ON public.genealogy_import_mappings
    FOR EACH ROW EXECUTE FUNCTION public.genealogy_import_mapping_history_guard();
