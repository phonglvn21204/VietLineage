-- VietLineage paid subscription catalog proposal (VND, 30-day periods).
-- Product proposal from docs/subscription-pricing-sales-plan-2026-11-11.md.
-- Review the price/quotas and use a backed-up target database before applying.
-- This file intentionally does not change subscription_settings (the FREE tier),
-- existing clan entitlements, historical orders, or payment-provider settings.
-- SANDBOX_30D remains available for existing local checkout demonstrations.

BEGIN;

WITH plans(code, name, description, price, duration_days) AS (
    VALUES
        ('FAMILY_30D', 'Gia đình',
         'Gói 30 ngày: tối đa 5 cây, 2.000 hồ sơ gia phả và 5 lượt phục chế ảnh.',
         49000::numeric(38, 2), 30),
        ('CLAN_30D', 'Dòng họ',
         'Gói 30 ngày: tối đa 20 cây, 10.000 hồ sơ gia phả và 20 lượt phục chế ảnh.',
         149000::numeric(38, 2), 30),
        ('HERITAGE_30D', 'Di sản',
         'Gói 30 ngày: tối đa 50 cây, 50.000 hồ sơ gia phả và 60 lượt phục chế ảnh.',
         399000::numeric(38, 2), 30)
), upsert AS (
    INSERT INTO public.subscriptions
        (created_at, updated_at, code, name, description, price, currency, duration_days, version, sale_enabled)
    SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, code, name, description, price, 'VND', duration_days, 0, true
    FROM plans
    ON CONFLICT (code) DO UPDATE SET
        name = EXCLUDED.name,
        description = EXCLUDED.description,
        price = EXCLUDED.price,
        currency = EXCLUDED.currency,
        duration_days = EXCLUDED.duration_days,
        sale_enabled = true,
        version = public.subscriptions.version + CASE WHEN
            (public.subscriptions.name, public.subscriptions.description, public.subscriptions.price,
             public.subscriptions.currency, public.subscriptions.duration_days, public.subscriptions.sale_enabled)
            IS DISTINCT FROM
            (EXCLUDED.name, EXCLUDED.description, EXCLUDED.price,
             EXCLUDED.currency, EXCLUDED.duration_days, EXCLUDED.sale_enabled)
            THEN 1 ELSE 0 END,
        updated_at = CASE WHEN
            (public.subscriptions.name, public.subscriptions.description, public.subscriptions.price,
             public.subscriptions.currency, public.subscriptions.duration_days, public.subscriptions.sale_enabled)
            IS DISTINCT FROM
            (EXCLUDED.name, EXCLUDED.description, EXCLUDED.price,
             EXCLUDED.currency, EXCLUDED.duration_days, EXCLUDED.sale_enabled)
            THEN CURRENT_TIMESTAMP ELSE public.subscriptions.updated_at END
    RETURNING id, code
)
INSERT INTO public.subscription_properties
    (created_at, updated_at, subscription_id, property_key, property_value)
SELECT CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, upsert.id, properties.property_key, properties.property_value
FROM upsert
JOIN (VALUES
    ('FAMILY_30D', 'MAX_TREES', '5'),
    ('FAMILY_30D', 'MAX_MEMBERS', '2000'),
    ('FAMILY_30D', 'MAX_RETRO_RESTORATIONS', '5'),
    ('CLAN_30D', 'MAX_TREES', '20'),
    ('CLAN_30D', 'MAX_MEMBERS', '10000'),
    ('CLAN_30D', 'MAX_RETRO_RESTORATIONS', '20'),
    ('HERITAGE_30D', 'MAX_TREES', '50'),
    ('HERITAGE_30D', 'MAX_MEMBERS', '50000'),
    ('HERITAGE_30D', 'MAX_RETRO_RESTORATIONS', '60')
) AS properties(code, property_key, property_value) ON properties.code = upsert.code
ON CONFLICT (subscription_id, property_key) DO UPDATE SET
    property_value = EXCLUDED.property_value,
    updated_at = CURRENT_TIMESTAMP
WHERE public.subscription_properties.property_value IS DISTINCT FROM EXCLUDED.property_value;

COMMIT;

-- Verify the proposed paid catalog. These are clan-wide tree/profile counts;
-- restoration counts are per paid period, with either restoration mode costing 1.
SELECT s.code, s.name, s.price, s.currency, s.duration_days, s.version, s.sale_enabled,
       max(p.property_value::integer) FILTER (WHERE p.property_key = 'MAX_TREES') AS max_trees,
       max(p.property_value::integer) FILTER (WHERE p.property_key = 'MAX_MEMBERS') AS max_members,
       max(p.property_value::integer) FILTER (WHERE p.property_key = 'MAX_RETRO_RESTORATIONS') AS max_retro_restorations
FROM public.subscriptions s
JOIN public.subscription_properties p ON p.subscription_id = s.id
WHERE s.code IN ('FAMILY_30D', 'CLAN_30D', 'HERITAGE_30D')
GROUP BY s.id, s.code, s.name, s.price, s.currency, s.duration_days, s.version, s.sale_enabled
ORDER BY s.price;

-- FREE limits are configured separately. Review this result before considering any change.
SELECT id, free_max_trees, free_max_members, version
FROM public.subscription_settings
WHERE id = 1;
