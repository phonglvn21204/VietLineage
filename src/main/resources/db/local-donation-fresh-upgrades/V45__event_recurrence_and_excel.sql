CREATE TABLE public.event_recurrence_series (
    id BIGSERIAL PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    clan_id BIGINT NOT NULL REFERENCES public.clans(id),
    created_by_user_id BIGINT REFERENCES public.users(id),
    responsible_user_id BIGINT REFERENCES public.users(id),
    related_member_id BIGINT REFERENCES public.family_members(id),
    location_id BIGINT REFERENCES public.locations(id),
    name VARCHAR(255) NOT NULL,
    description TEXT,
    event_type VARCHAR(32) NOT NULL CHECK (event_type IN ('MEMORIAL','CLAN_MEETING','CLAN_ACTIVITY','OTHER')),
    pattern VARCHAR(32) NOT NULL CHECK (pattern IN ('WEEKLY','MONTHLY','YEARLY_SOLAR','YEARLY_LUNAR')),
    interval_count INT NOT NULL DEFAULT 1 CHECK (interval_count BETWEEN 1 AND 52),
    start_date DATE NOT NULL,
    start_time_of_day TIME NOT NULL,
    duration_minutes INT CHECK (duration_minutes IS NULL OR (duration_minutes >= 1 AND duration_minutes <= 43200)),
    lunar_month INT CHECK (lunar_month IS NULL OR (lunar_month BETWEEN 1 AND 12)),
    lunar_day INT CHECK (lunar_day IS NULL OR (lunar_day BETWEEN 1 AND 30)),
    lunar_leap_month BOOLEAN,
    leap_policy VARCHAR(32) CHECK (leap_policy IS NULL OR leap_policy IN ('UNSPECIFIED','LEAP_ONLY','REGULAR_MONTH','BOTH')),
    day30_policy VARCHAR(32) CHECK (day30_policy IS NULL OR day30_policy IN ('UNSPECIFIED','EXACT_ONLY','LAST_DAY')),
    end_condition VARCHAR(32) NOT NULL CHECK (end_condition IN ('NEVER','UNTIL_DATE','AFTER_COUNT')),
    until_date DATE,
    max_occurrences INT CHECK (max_occurrences IS NULL OR (max_occurrences >= 1 AND max_occurrences <= 100)),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','STOPPED')),
    generated_count INT NOT NULL DEFAULT 0 CHECK (generated_count >= 0),
    stopped_at TIMESTAMP,
    stopped_by_user_id BIGINT REFERENCES public.users(id),
    CHECK (
        (pattern <> 'YEARLY_LUNAR' AND lunar_month IS NULL AND lunar_day IS NULL AND lunar_leap_month IS NULL)
        OR (pattern = 'YEARLY_LUNAR' AND lunar_month IS NOT NULL AND lunar_day IS NOT NULL AND lunar_leap_month IS NOT NULL
            AND leap_policy IS NOT NULL AND leap_policy <> 'UNSPECIFIED'
            AND day30_policy IS NOT NULL AND day30_policy <> 'UNSPECIFIED')
    ),
    CHECK (
        (end_condition = 'NEVER' AND until_date IS NULL AND max_occurrences IS NULL)
        OR (end_condition = 'UNTIL_DATE' AND until_date IS NOT NULL AND until_date >= start_date AND max_occurrences IS NULL)
        OR (end_condition = 'AFTER_COUNT' AND max_occurrences IS NOT NULL AND until_date IS NULL)
    )
);
CREATE INDEX ix_event_recurrence_series_clan ON public.event_recurrence_series(clan_id, status, id);

ALTER TABLE public.events ADD COLUMN recurrence_series_id BIGINT REFERENCES public.event_recurrence_series(id);
ALTER TABLE public.events ADD COLUMN recurrence_index INT;
ALTER TABLE public.events ADD COLUMN recurrence_occurrence_key VARCHAR(120);
ALTER TABLE public.events ADD CONSTRAINT uk_events_recurrence_occurrence_key UNIQUE (recurrence_occurrence_key);
ALTER TABLE public.events ADD CONSTRAINT ck_events_recurrence_metadata CHECK (
    (recurrence_series_id IS NULL AND recurrence_index IS NULL AND recurrence_occurrence_key IS NULL)
    OR (recurrence_series_id IS NOT NULL AND recurrence_index IS NOT NULL AND recurrence_index >= 0 AND recurrence_occurrence_key IS NOT NULL)
);
CREATE INDEX ix_events_recurrence_series ON public.events(recurrence_series_id, start_time, id);

CREATE TABLE public.genealogy_excel_imports (
    id BIGSERIAL PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    clan_id BIGINT NOT NULL REFERENCES public.clans(id),
    tree_id BIGINT NOT NULL REFERENCES public.family_trees(id),
    actor_user_id BIGINT NOT NULL REFERENCES public.users(id),
    idempotency_key VARCHAR(128) NOT NULL,
    file_sha256 VARCHAR(64) NOT NULL,
    preview_hash VARCHAR(64) NOT NULL,
    tree_version_before BIGINT NOT NULL,
    tree_version_after BIGINT NOT NULL,
    imported_member_count INT NOT NULL CHECK (imported_member_count >= 0),
    imported_relationship_count INT NOT NULL CHECK (imported_relationship_count >= 0),
    status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED')),
    result_json TEXT NOT NULL,
    CONSTRAINT uk_excel_import_tree_idempotency UNIQUE (tree_id, idempotency_key),
    CONSTRAINT uk_excel_import_tree_file_sha UNIQUE (tree_id, file_sha256)
);
CREATE INDEX ix_genealogy_excel_imports_tree ON public.genealogy_excel_imports(tree_id, id);
