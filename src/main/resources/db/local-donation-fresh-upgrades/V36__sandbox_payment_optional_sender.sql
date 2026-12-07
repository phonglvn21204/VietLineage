-- New Sandbox requests have no payer identity. Preserve legacy snapshots and guards.
ALTER TABLE public.donation_sandbox_payments ALTER COLUMN sender_account_number DROP NOT NULL;
