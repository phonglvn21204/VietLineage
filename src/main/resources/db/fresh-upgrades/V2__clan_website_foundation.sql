-- Website foundation only. Preserve legacy content and all applied baseline files.
ALTER TABLE public.clan_websites RENAME CONSTRAINT uk_2op60y8otnnlenh587c243t0s TO uk_clan_websites_clan;
ALTER TABLE public.clan_websites RENAME CONSTRAINT uk_e3tok8jlheqegd31s6j0tearu TO uk_clan_websites_slug;

ALTER TABLE public.clan_websites
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN visibility varchar(20) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN audience_epoch bigint NOT NULL DEFAULT 0,
    ADD COLUMN access_epoch bigint NOT NULL DEFAULT 0,
    ADD COLUMN published_owner_id bigint,
    ADD COLUMN published_at timestamptz,
    ADD COLUMN published_audience_epoch bigint,
    ADD CONSTRAINT fk_website_published_owner FOREIGN KEY (published_owner_id) REFERENCES public.users(id),
    ADD CONSTRAINT ck_website_version CHECK (version >= 0),
    ADD CONSTRAINT ck_website_epochs CHECK (audience_epoch >= 0 AND access_epoch >= 0),
    ADD CONSTRAINT ck_website_visibility CHECK (visibility IN ('PRIVATE','PUBLIC','PROTECTED')),
    ADD CONSTRAINT ck_website_publication CHECK (
        (published_owner_id IS NULL AND published_at IS NULL AND published_audience_epoch IS NULL)
        OR (published_owner_id IS NOT NULL AND published_at IS NOT NULL AND published_audience_epoch IS NOT NULL
            AND published_audience_epoch >= 0 AND published_audience_epoch <= audience_epoch)),
    ADD CONSTRAINT ck_website_reviewed_metadata CHECK (published_at IS NULL OR
        (title IS NOT NULL AND char_length(trim(title)) BETWEEN 1 AND 255
            AND description IS NOT NULL AND char_length(trim(description)) BETWEEN 1 AND 5000
            AND slug IS NOT NULL AND char_length(slug) BETWEEN 3 AND 63
            AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'
            AND slug NOT IN ('admin','api','access','content','me','posts') AND theme IS NOT NULL AND theme='DEFAULT'));

CREATE INDEX idx_website_published_owner ON public.clan_websites(published_owner_id);

