-- Cancellation records intent only; all purchased periods retain their original bounds and quotas.
ALTER TABLE clan_subscription_periods
    ADD COLUMN cancellation_requested_at TIMESTAMPTZ;
