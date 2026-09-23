-- TASK 12B.1: REVIEW / APPROVAL REQUIRED. Do NOT execute automatically.
-- Apply ONLY after tested backup, with backend stopped, once owner_id/trusted_issuance
-- semantics and owner recovery policy have been accepted by the project owner.
-- Pre-existing clans keep owner_id NULL: never auto-grant ownership from old LEADER roles.
-- Pre-existing invitations default FALSE: old client-forged inviterId is untrusted.
BEGIN;
ALTER TABLE public.clans ADD COLUMN IF NOT EXISTS owner_id BIGINT;
ALTER TABLE public.invitations ADD COLUMN IF NOT EXISTS trusted_issuance BOOLEAN;
UPDATE public.invitations SET trusted_issuance = FALSE WHERE trusted_issuance IS NULL;
ALTER TABLE public.invitations ALTER COLUMN trusted_issuance SET DEFAULT FALSE;
ALTER TABLE public.invitations ALTER COLUMN trusted_issuance SET NOT NULL;
DO $$
BEGIN
    IF NOT EXISTS (
      SELECT 1 FROM pg_constraint
      WHERE conname = 'fk_clans_owner' AND conrelid = 'public.clans'::regclass
    ) THEN
      ALTER TABLE public.clans ADD CONSTRAINT fk_clans_owner
      FOREIGN KEY (owner_id) REFERENCES public.users(id);
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_clans_owner ON public.clans(owner_id);
COMMIT;
-- Evidence checks (read-only), capture to memory.md after actual run:
-- SELECT COUNT(*) AS clans_total, COUNT(owner_id) AS clans_verified_owner FROM public.clans;
-- SELECT trusted_issuance, COUNT(*) FROM public.invitations GROUP BY 1;
-- SELECT column_name, data_type, is_nullable, column_default
-- FROM information_schema.columns WHERE table_schema='public'
--   AND ((table_name='clans' AND column_name='owner_id')
--     OR (table_name='invitations' AND column_name='trusted_issuance'));
-- SELECT conname FROM pg_constraint WHERE conname='fk_clans_owner';
-- SELECT indexname FROM pg_indexes WHERE indexname='idx_clans_owner';
