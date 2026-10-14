-- Post publication foundation. Never infer review from a legacy status or timestamp.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM public.posts WHERE slug IS NOT NULL GROUP BY website_id,slug HAVING count(*) > 1) THEN
        RAISE EXCEPTION USING ERRCODE='23505', CONSTRAINT='uk_posts_website_slug',
            MESSAGE='Existing post identifiers require manual review before upgrade';
    END IF;
END $$;

ALTER TABLE public.posts
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN published_at timestamptz,
    ADD COLUMN published_owner_id bigint,
    ADD COLUMN published_audience_epoch bigint,
    ADD COLUMN published_version bigint,
    ADD CONSTRAINT uk_posts_website_slug UNIQUE (website_id,slug),
    ADD CONSTRAINT fk_posts_published_owner FOREIGN KEY (published_owner_id) REFERENCES public.users(id),
    ADD CONSTRAINT ck_posts_version CHECK (version >= 0),
    ADD CONSTRAINT ck_posts_publication CHECK (
        (published_at IS NULL AND published_owner_id IS NULL AND published_audience_epoch IS NULL AND published_version IS NULL)
        OR (published_at IS NOT NULL AND published_owner_id IS NOT NULL AND published_audience_epoch IS NOT NULL
            AND published_version IS NOT NULL AND published_audience_epoch >= 0
            AND published_version >= 0 AND published_version <= version)),
    ADD CONSTRAINT ck_posts_reviewed_content CHECK (published_at IS NULL OR
        (title IS NOT NULL AND char_length(trim(title)) BETWEEN 1 AND 255
            AND content IS NOT NULL AND char_length(trim(content)) BETWEEN 1 AND 50000
            AND (excerpt IS NULL OR char_length(trim(excerpt)) <= 255)
            AND slug IS NOT NULL AND char_length(slug) BETWEEN 3 AND 100
            AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'
            AND slug NOT IN ('admin','api','access','content','me','posts') AND status IS NOT NULL));

CREATE INDEX idx_posts_website_order ON public.posts(website_id,id DESC);
CREATE INDEX idx_posts_publication_order ON public.posts(website_id,published_at DESC,id DESC) WHERE status='PUBLISHED';
CREATE INDEX idx_posts_published_owner ON public.posts(published_owner_id);
