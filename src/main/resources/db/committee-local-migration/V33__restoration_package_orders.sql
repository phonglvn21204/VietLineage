ALTER TABLE public.subscription_orders ADD COLUMN restoration_period_id bigint;
ALTER TABLE public.subscription_orders
    ADD CONSTRAINT fk_subscription_order_restoration_period
        FOREIGN KEY (clan_id, restoration_period_id)
        REFERENCES public.clan_subscription_periods(clan_id, id);
CREATE INDEX ix_subscription_orders_restoration_period
    ON public.subscription_orders(restoration_period_id, order_state);
