-- Index both traversal directions; preserve all genealogy rows and existing history.
CREATE INDEX idx_relationship_scope_from
    ON public.family_relationships (family_tree_id, from_member_id, status, relationship_type, id);
CREATE INDEX idx_relationship_scope_to
    ON public.family_relationships (family_tree_id, to_member_id, status, relationship_type, id);
