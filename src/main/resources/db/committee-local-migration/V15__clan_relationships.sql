-- Keep the FROM tree as the stable origin; the TO member may belong to another tree
-- in the same clan. Legacy unscoped rows remain quarantined by the ACCEPTED checks.
ALTER TABLE public.family_relationships DROP CONSTRAINT fk_relationship_to_tree;

CREATE FUNCTION public.check_relationship_clan() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    origin_clan bigint;
    target_clan bigint;
    target_tree bigint;
BEGIN
    IF NEW.family_tree_id IS NULL THEN
        RETURN NEW;
    END IF;
    SELECT clan_id INTO origin_clan FROM public.family_trees WHERE id = NEW.family_tree_id;
    SELECT m.family_tree_id, t.clan_id INTO target_tree, target_clan
        FROM public.family_members m JOIN public.family_trees t ON t.id = m.family_tree_id
        WHERE m.id = NEW.to_member_id;
    IF origin_clan IS NULL OR target_clan IS DISTINCT FROM origin_clan
        OR (target_tree <> NEW.family_tree_id
            AND (NEW.relationship_type IS NULL OR NEW.relationship_type NOT IN ('PARENT_CHILD', 'SPOUSE'))) THEN
        RAISE EXCEPTION 'Relationship endpoints must have a valid clan scope'
            USING ERRCODE = '23514', CONSTRAINT = 'ck_relationship_clan';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER relationship_clan_guard BEFORE INSERT OR UPDATE ON public.family_relationships
    FOR EACH ROW EXECUTE FUNCTION public.check_relationship_clan();

-- Reassignment has no supported workflow. Prohibiting it also closes the race where
-- an endpoint changes clan after the relationship trigger has checked its scope.
CREATE FUNCTION public.keep_genealogy_scope() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (to_jsonb(OLD) -> TG_ARGV[0]) IS DISTINCT FROM (to_jsonb(NEW) -> TG_ARGV[0]) THEN
        RAISE EXCEPTION 'Genealogy scope reassignment is not supported'
            USING ERRCODE = '23514', CONSTRAINT = 'ck_genealogy_scope_immutable';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER member_tree_immutable BEFORE UPDATE OF family_tree_id ON public.family_members
    FOR EACH ROW EXECUTE FUNCTION public.keep_genealogy_scope('family_tree_id');
CREATE TRIGGER tree_clan_immutable BEFORE UPDATE OF clan_id ON public.family_trees
    FOR EACH ROW EXECUTE FUNCTION public.keep_genealogy_scope('clan_id');

DROP INDEX public.uk_accepted_biological_parent;
CREATE UNIQUE INDEX uk_accepted_biological_parent ON public.family_relationships(to_member_id,parent_role)
    WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL'
        AND parent_role IN ('FATHER','MOTHER');
DROP INDEX public.uk_accepted_biological_pair;
CREATE UNIQUE INDEX uk_accepted_biological_pair ON public.family_relationships(from_member_id,to_member_id)
    WHERE status='ACCEPTED' AND relationship_type='PARENT_CHILD' AND parentage_kind='BIOLOGICAL';

-- Validate pre-existing scoped rows, including disputed rows, before opening writes.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM public.family_relationships r
        JOIN public.family_trees origin ON origin.id = r.family_tree_id
        JOIN public.family_members m ON m.id = r.to_member_id
        JOIN public.family_trees target ON target.id = m.family_tree_id
        WHERE origin.clan_id IS NULL OR target.clan_id IS DISTINCT FROM origin.clan_id
            OR (origin.id <> target.id AND (r.relationship_type IS NULL
                OR r.relationship_type NOT IN ('PARENT_CHILD','SPOUSE')))
    ) THEN
        RAISE EXCEPTION 'Resolve invalid relationship scopes before upgrading';
    END IF;
END;
$$;
