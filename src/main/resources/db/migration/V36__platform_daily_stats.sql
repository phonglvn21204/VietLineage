CREATE TABLE IF NOT EXISTS public.platform_daily_stats (
    stat_date DATE PRIMARY KEY,
    total_users BIGINT NOT NULL DEFAULT 0,
    new_users BIGINT NOT NULL DEFAULT 0,
    total_clans BIGINT NOT NULL DEFAULT 0,
    new_clans BIGINT NOT NULL DEFAULT 0,
    total_trees BIGINT NOT NULL DEFAULT 0,
    total_members BIGINT NOT NULL DEFAULT 0,
    paid_orders BIGINT NOT NULL DEFAULT 0,
    daily_paid_orders BIGINT NOT NULL DEFAULT 0,
    total_revenue_vnd BIGINT NOT NULL DEFAULT 0,
    daily_revenue_vnd BIGINT NOT NULL DEFAULT 0,
    active_subscriptions BIGINT NOT NULL DEFAULT 0,
    total_restorations BIGINT NOT NULL DEFAULT 0,
    daily_restorations BIGINT NOT NULL DEFAULT 0,
    computed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
