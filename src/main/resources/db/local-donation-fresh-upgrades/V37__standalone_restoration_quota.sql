ALTER TABLE public.restoration_requests DROP CONSTRAINT ck_restoration_modern;
ALTER TABLE public.restoration_requests
    ADD CONSTRAINT ck_restoration_modern CHECK (
        (clan_id IS NULL AND subscription_period_id IS NULL AND source_upload_id IS NULL AND quota_state IS NULL)
        OR (clan_id IS NOT NULL AND requester_id IS NOT NULL
            AND source_upload_id IS NOT NULL AND quota_state IS NOT NULL AND status IS NOT NULL
            AND idempotency_key IS NOT NULL AND request_digest IS NOT NULL AND queued_at IS NOT NULL
            AND provider_code IS NOT NULL AND model IS NOT NULL AND prompt_version IS NOT NULL
            AND adapter_config_revision IS NOT NULL AND mode IS NOT NULL
            AND mode IN ('RESTORE','RESTORE_AND_COLORIZE')
            AND ((status IN ('PENDING','PROCESSING','SAVING','UNKNOWN') AND quota_state='RESERVED')
                OR (status='DONE' AND quota_state='CONSUMED' AND restored_media_id IS NOT NULL
                    AND result_key IS NOT NULL AND result_checksum IS NOT NULL AND completed_at IS NOT NULL)
                OR (status IN ('FAILED','REJECTED','CANCELLED') AND quota_state='RELEASED'
                    AND completed_at IS NOT NULL))));
