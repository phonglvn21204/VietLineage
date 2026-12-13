-- Album classification only: existing rows stay unassigned, without granting new access.
ALTER TABLE public.media_albums ADD COLUMN branch_id bigint
    CONSTRAINT fk_media_album_branch REFERENCES public.family_branches(id);
CREATE INDEX idx_media_albums_clan_branch_id ON public.media_albums(clan_id,branch_id,id);

CREATE INDEX idx_member_media_asset_member ON public.family_member_media(media_asset_id,family_member_id);

CREATE FUNCTION public.check_media_album_branch_scope() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.branch_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM public.family_branches b JOIN public.family_trees t ON t.id=b.tree_id
        WHERE b.id=NEW.branch_id AND t.clan_id=NEW.clan_id
    ) THEN
        RAISE EXCEPTION 'Album branch must belong to the album clan'
            USING ERRCODE='23514', CONSTRAINT='ck_media_album_branch_clan';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER media_album_branch_scope_guard BEFORE INSERT OR UPDATE OF branch_id,clan_id ON public.media_albums
    FOR EACH ROW EXECUTE FUNCTION public.check_media_album_branch_scope();
