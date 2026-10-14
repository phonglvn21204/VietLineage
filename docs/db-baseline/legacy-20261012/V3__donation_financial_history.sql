-- Financial foundation only. No legacy reconciliation or bank/proof provider is enabled by this migration.
ALTER TABLE donation_commands DROP CONSTRAINT ck_donation_command;
ALTER TABLE donation_commands ADD CONSTRAINT ck_donation_command CHECK (
    result_version >= 0 AND length(request_digest) = 64 AND length(trim(idempotency_key)) > 0
    AND operation IN ('CREATE_DONATION','REVIEW','APPROVE_REFUND','RECORD_REFUND','ADJUST','DISPOSITION',
        'REQUEST_REFUND','WITHDRAW_REFUND','RELEASE_REFUND','OPEN_ISSUE','REVIEW_ISSUE','AMOUNT_CONSENT'));

CREATE TABLE donation_bank_transactions (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_bank_donation REFERENCES donations(id),
    account_identity_id bigint NOT NULL CONSTRAINT fk_bank_account REFERENCES fund_account_identities(id),
    recorded_by_id bigint NOT NULL CONSTRAINT fk_bank_actor REFERENCES users(id),
    direction varchar(3) NOT NULL, reference_namespace varchar(64) COLLATE "C" NOT NULL,
    reference_scope varchar(128) COLLATE "C" NOT NULL, reference_value varchar(128) COLLATE "C" NOT NULL,
    amount numeric NOT NULL, bank_occurred_at timestamp(6) NOT NULL,
    CONSTRAINT ck_donation_bank_transaction CHECK (direction IN ('IN','OUT') AND amount > 0
        AND amount <= 999999999999 AND amount = floor(amount) AND length(reference_value) > 0
        AND length(reference_namespace) > 0 AND length(reference_scope) > 0),
    CONSTRAINT uk_donation_bank_transaction UNIQUE
        (account_identity_id,direction,reference_namespace,reference_scope,reference_value),
    CONSTRAINT uk_donation_bank_scope UNIQUE (id,donation_id,direction)
);

CREATE TABLE donation_refund_requests (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_refund_donation REFERENCES donations(id), version bigint NOT NULL,
    requested_amount numeric NOT NULL, approved_amount numeric NOT NULL,
    completed_amount numeric NOT NULL, released_amount numeric NOT NULL, status varchar(32) NOT NULL,
    CONSTRAINT uk_donation_refund_scope UNIQUE (id,donation_id),
    CONSTRAINT ck_donation_refund_amounts CHECK (version >= 0 AND requested_amount > 0
        AND requested_amount <= 999999999999 AND requested_amount = floor(requested_amount)
        AND approved_amount >= 0 AND completed_amount >= 0 AND released_amount >= 0
        AND approved_amount = floor(approved_amount) AND completed_amount = floor(completed_amount)
        AND released_amount = floor(released_amount) AND completed_amount + released_amount <= approved_amount
        AND approved_amount <= requested_amount AND (
            (status IN ('REQUESTED','REJECTED','WITHDRAWN') AND approved_amount = 0)
            OR (status = 'APPROVED' AND approved_amount > 0 AND completed_amount = 0 AND released_amount = 0)
            OR (status = 'PARTIALLY_COMPLETED' AND completed_amount > 0 AND completed_amount < approved_amount AND released_amount = 0)
            OR (status = 'COMPLETED' AND completed_amount = approved_amount AND approved_amount > 0 AND released_amount = 0)
            OR (status = 'RELEASED' AND released_amount = approved_amount AND approved_amount > 0 AND completed_amount = 0)
            OR (status = 'PARTIALLY_RELEASED' AND completed_amount > 0 AND released_amount > 0 AND completed_amount + released_amount = approved_amount)))
);

CREATE TABLE donation_proof_uploads (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_upload_donation REFERENCES donations(id),
    actor_id bigint NOT NULL CONSTRAINT fk_upload_actor REFERENCES users(id),
    refund_request_id bigint CONSTRAINT fk_upload_refund REFERENCES donation_refund_requests(id),
    version bigint NOT NULL, expected_donation_version bigint NOT NULL, purpose varchar(32) NOT NULL,
    size_bytes bigint NOT NULL, mime varchar(32) NOT NULL, state varchar(16) NOT NULL,
    pending_key varchar(255) NOT NULL, sealed_key varchar(255), claim_token varchar(36),
    expires_at timestamp(6) with time zone NOT NULL, lease_until timestamp(6) with time zone, proof_id bigint,
    CONSTRAINT fk_upload_refund_scope FOREIGN KEY (refund_request_id,donation_id)
        REFERENCES donation_refund_requests(id,donation_id),
    CONSTRAINT ck_donation_proof_upload CHECK (version >= 0 AND expected_donation_version >= 0
        AND size_bytes BETWEEN 1 AND 5242880 AND mime IN ('image/jpeg','image/png','image/webp')
        AND state IN ('PENDING','VERIFYING','VERIFIED','FAILED')
        AND ((purpose = 'REFUND_TRANSFER' AND refund_request_id IS NOT NULL)
            OR (purpose IN ('DONOR_RECEIPT','REVIEW','ADJUSTMENT') AND refund_request_id IS NULL))),
    CONSTRAINT ck_donation_proof_claim CHECK ((state <> 'VERIFYING' OR
        (claim_token IS NOT NULL AND sealed_key IS NOT NULL AND lease_until IS NOT NULL))
        AND (state <> 'VERIFIED' OR proof_id IS NOT NULL)),
    CONSTRAINT uk_donation_pending_key UNIQUE (pending_key),
    CONSTRAINT uk_donation_upload_binding UNIQUE (id,donation_id,actor_id,purpose)
);

CREATE TABLE donation_proofs (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_proof_donation REFERENCES donations(id),
    actor_id bigint NOT NULL CONSTRAINT fk_proof_actor REFERENCES users(id),
    refund_request_id bigint CONSTRAINT fk_proof_refund REFERENCES donation_refund_requests(id),
    purpose varchar(32) NOT NULL, size_bytes bigint NOT NULL, mime varchar(32) NOT NULL,
    sealed_key varchar(255) NOT NULL, upload_id bigint NOT NULL CONSTRAINT fk_proof_upload REFERENCES donation_proof_uploads(id),
    CONSTRAINT fk_proof_refund_scope FOREIGN KEY (refund_request_id,donation_id)
        REFERENCES donation_refund_requests(id,donation_id),
    CONSTRAINT fk_proof_upload_binding FOREIGN KEY (upload_id,donation_id,actor_id,purpose)
        REFERENCES donation_proof_uploads(id,donation_id,actor_id,purpose),
    CONSTRAINT ck_donation_proof CHECK (size_bytes BETWEEN 1 AND 5242880 AND mime IN ('image/jpeg','image/png','image/webp')
        AND ((purpose = 'REFUND_TRANSFER' AND refund_request_id IS NOT NULL)
            OR (purpose IN ('DONOR_RECEIPT','REVIEW','ADJUSTMENT') AND refund_request_id IS NULL))),
    CONSTRAINT uk_donation_proof_upload UNIQUE (upload_id),
    CONSTRAINT uk_donation_proof_ticket UNIQUE (id,upload_id),
    CONSTRAINT uk_donation_sealed_key UNIQUE (sealed_key),
    CONSTRAINT uk_donation_proof_scope UNIQUE (id,donation_id,purpose),
    CONSTRAINT uk_donation_proof_request UNIQUE (id,refund_request_id),
    CONSTRAINT uk_donation_proof_actor UNIQUE (id,actor_id)
);
ALTER TABLE donation_proof_uploads ADD CONSTRAINT fk_upload_proof FOREIGN KEY (proof_id) REFERENCES donation_proofs(id);
ALTER TABLE donation_proof_uploads ADD CONSTRAINT fk_upload_proof_ticket FOREIGN KEY (proof_id,id)
    REFERENCES donation_proofs(id,upload_id);

CREATE TABLE donation_financial_entries (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_entry_donation REFERENCES donations(id),
    actor_id bigint NOT NULL CONSTRAINT fk_entry_actor REFERENCES users(id),
    bank_transaction_id bigint CONSTRAINT fk_entry_bank REFERENCES donation_bank_transactions(id),
    proof_id bigint CONSTRAINT fk_entry_proof REFERENCES donation_proofs(id),
    refund_request_id bigint CONSTRAINT fk_entry_refund REFERENCES donation_refund_requests(id),
    target_campaign_id bigint CONSTRAINT fk_entry_campaign REFERENCES donation_campaigns(id),
    kind varchar(32) NOT NULL, result_version bigint NOT NULL, self_reviewed boolean NOT NULL,
    amount numeric, previous_amount numeric, reason varchar(2000), reference_digest varchar(64),
    bank_direction varchar(3), proof_purpose varchar(32), issue_state varchar(32),
    parent_entry_id bigint CONSTRAINT fk_entry_parent REFERENCES donation_financial_entries(id),
    source_campaign_version bigint, target_campaign_version bigint,
    CONSTRAINT ck_donation_financial_entry CHECK (result_version >= 0 AND length(kind) > 0
        AND ((bank_transaction_id IS NULL AND bank_direction IS NULL)
            OR (bank_transaction_id IS NOT NULL AND bank_direction IN ('IN','OUT')))),
    CONSTRAINT ck_donation_entry_amount CHECK (amount IS NULL OR
        (amount BETWEEN 0 AND 999999999999 AND amount = floor(amount))),
    CONSTRAINT ck_donation_entry_operation CHECK (
        (kind NOT IN ('CONFIRM_RECEIPT','REFUND_TRANSFER','ADJUST') OR
            (proof_id IS NOT NULL AND amount IS NOT NULL AND reason IS NOT NULL))
        AND (kind <> 'CONFIRM_RECEIPT' OR (bank_transaction_id IS NOT NULL AND bank_direction = 'IN' AND proof_purpose = 'REVIEW'))
        AND (kind <> 'REFUND_TRANSFER' OR (bank_transaction_id IS NOT NULL AND bank_direction = 'OUT'
            AND proof_purpose = 'REFUND_TRANSFER' AND refund_request_id IS NOT NULL))
        AND (kind <> 'ADJUST' OR (bank_transaction_id IS NOT NULL AND bank_direction = 'IN' AND proof_purpose = 'ADJUSTMENT'))),
    CONSTRAINT uk_donation_journal_version UNIQUE (donation_id,result_version),
    CONSTRAINT uk_donation_entry_scope UNIQUE (id,donation_id),
    CONSTRAINT fk_entry_parent_scope FOREIGN KEY (parent_entry_id,donation_id)
        REFERENCES donation_financial_entries(id,donation_id),
    CONSTRAINT uk_donation_consumed_proof UNIQUE (proof_id),
    CONSTRAINT fk_entry_bank_scope FOREIGN KEY (bank_transaction_id,donation_id,bank_direction)
        REFERENCES donation_bank_transactions(id,donation_id,direction),
    CONSTRAINT fk_entry_refund_scope FOREIGN KEY (refund_request_id,donation_id)
        REFERENCES donation_refund_requests(id,donation_id),
    CONSTRAINT fk_entry_proof_scope FOREIGN KEY (proof_id,donation_id,proof_purpose)
        REFERENCES donation_proofs(id,donation_id,purpose),
    CONSTRAINT fk_entry_proof_request FOREIGN KEY (proof_id,refund_request_id)
        REFERENCES donation_proofs(id,refund_request_id),
    CONSTRAINT fk_entry_proof_actor FOREIGN KEY (proof_id,actor_id) REFERENCES donation_proofs(id,actor_id)
);
-- Corrections retain the original IN transaction; they are not new receipt consumption.
CREATE UNIQUE INDEX uk_donation_receipt_consumption ON donation_financial_entries(bank_transaction_id)
    WHERE kind IN ('CONFIRM_RECEIPT','REFUND_TRANSFER');

CREATE INDEX idx_donation_donor_history ON donations(donor_id,created_at DESC,id DESC);
CREATE INDEX idx_donation_owner_ledger ON donations(clan_id,created_at DESC,id DESC);
CREATE INDEX idx_donation_financial_history ON donation_financial_entries(donation_id,id);
CREATE INDEX idx_donation_refund_history ON donation_refund_requests(donation_id,id);
CREATE INDEX idx_donation_proof_history ON donation_proofs(donation_id,id);

CREATE FUNCTION vl_donation_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Financial history is immutable' USING ERRCODE = '23514', CONSTRAINT = 'ck_donation_immutable_history';
END $$;
CREATE TRIGGER trg_donation_bank_immutable BEFORE UPDATE OR DELETE ON donation_bank_transactions
    FOR EACH ROW EXECUTE FUNCTION vl_donation_append_only();
CREATE TRIGGER trg_donation_entry_immutable BEFORE UPDATE OR DELETE ON donation_financial_entries
    FOR EACH ROW EXECUTE FUNCTION vl_donation_append_only();
CREATE TRIGGER trg_donation_proof_immutable BEFORE UPDATE OR DELETE ON donation_proofs
    FOR EACH ROW EXECUTE FUNCTION vl_donation_append_only();

CREATE FUNCTION vl_donation_financial_scope() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE origin varchar; identity_id bigint; source_clan bigint; target_clan bigint; target_identity bigint;
BEGIN
    SELECT d.record_origin,d.clan_id,a.identity_id INTO origin,source_clan,identity_id
        FROM donations d LEFT JOIN fund_account_versions v ON v.id=d.fund_account_version_id
        LEFT JOIN fund_accounts a ON a.id=v.fund_account_id WHERE d.id=NEW.donation_id;
    IF origin IS DISTINCT FROM 'MVP_RECORDED' THEN
        RAISE EXCEPTION 'Financial origin is unavailable' USING ERRCODE='23514', CONSTRAINT='ck_donation_financial_origin';
    END IF;
    IF TG_TABLE_NAME = 'donation_bank_transactions' THEN
        IF NEW.account_identity_id IS DISTINCT FROM identity_id THEN
            RAISE EXCEPTION 'Bank account scope mismatch' USING ERRCODE='23514', CONSTRAINT='ck_donation_bank_account_scope';
        END IF;
    END IF;
    IF TG_TABLE_NAME = 'donation_financial_entries' THEN
        IF NEW.target_campaign_id IS NOT NULL THEN
            SELECT c.clan_id,a.identity_id INTO target_clan,target_identity FROM donation_campaigns c
                JOIN fund_account_versions v ON v.id=c.fund_account_version_id
                JOIN fund_accounts a ON a.id=v.fund_account_id WHERE c.id=NEW.target_campaign_id;
            IF target_clan IS DISTINCT FROM source_clan OR target_identity IS DISTINCT FROM identity_id THEN
                RAISE EXCEPTION 'Disposition scope mismatch' USING ERRCODE='23514', CONSTRAINT='ck_donation_disposition_scope';
            END IF;
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_donation_bank_scope BEFORE INSERT ON donation_bank_transactions
    FOR EACH ROW EXECUTE FUNCTION vl_donation_financial_scope();
CREATE TRIGGER trg_donation_entry_scope BEFORE INSERT ON donation_financial_entries
    FOR EACH ROW EXECUTE FUNCTION vl_donation_financial_scope();
CREATE TRIGGER trg_donation_refund_origin BEFORE INSERT ON donation_refund_requests
    FOR EACH ROW EXECUTE FUNCTION vl_donation_financial_scope();
CREATE TRIGGER trg_donation_proof_origin BEFORE INSERT ON donation_proofs
    FOR EACH ROW EXECUTE FUNCTION vl_donation_financial_scope();
CREATE TRIGGER trg_donation_upload_origin BEFORE INSERT ON donation_proof_uploads
    FOR EACH ROW EXECUTE FUNCTION vl_donation_financial_scope();

CREATE FUNCTION vl_donation_refund_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Refund history cannot be deleted' USING ERRCODE='23514', CONSTRAINT='ck_donation_refund_transition';
    END IF;
    IF NEW.donation_id IS DISTINCT FROM OLD.donation_id
        OR NEW.requested_amount IS DISTINCT FROM OLD.requested_amount OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.version <> OLD.version + 1 OR NEW.completed_amount < OLD.completed_amount OR NEW.released_amount < OLD.released_amount
        OR (OLD.status IN ('REJECTED','WITHDRAWN','COMPLETED','RELEASED','PARTIALLY_RELEASED'))
        OR (OLD.status <> 'REQUESTED' AND NEW.approved_amount IS DISTINCT FROM OLD.approved_amount) THEN
        RAISE EXCEPTION 'Refund history cannot be rewritten' USING ERRCODE='23514', CONSTRAINT='ck_donation_refund_transition';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_donation_refund_guard BEFORE UPDATE OR DELETE ON donation_refund_requests
    FOR EACH ROW EXECUTE FUNCTION vl_donation_refund_guard();

CREATE FUNCTION vl_donation_upload_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Proof provenance cannot be deleted' USING ERRCODE='23514', CONSTRAINT='ck_donation_upload_transition';
    END IF;
    IF NEW.donation_id IS DISTINCT FROM OLD.donation_id OR NEW.actor_id IS DISTINCT FROM OLD.actor_id
        OR NEW.refund_request_id IS DISTINCT FROM OLD.refund_request_id OR NEW.purpose IS DISTINCT FROM OLD.purpose
        OR NEW.expected_donation_version IS DISTINCT FROM OLD.expected_donation_version
        OR NEW.pending_key IS DISTINCT FROM OLD.pending_key OR NEW.mime IS DISTINCT FROM OLD.mime
        OR NEW.size_bytes IS DISTINCT FROM OLD.size_bytes OR NEW.expires_at IS DISTINCT FROM OLD.expires_at
        OR NEW.created_at IS DISTINCT FROM OLD.created_at OR NEW.version <> OLD.version + 1
        OR OLD.state IN ('VERIFIED','FAILED')
        OR (OLD.state='PENDING' AND NEW.state NOT IN ('VERIFYING','FAILED'))
        OR (OLD.state='VERIFYING' AND NEW.state NOT IN ('VERIFYING','VERIFIED','FAILED')) THEN
        RAISE EXCEPTION 'Proof provenance cannot be rewritten' USING ERRCODE='23514', CONSTRAINT='ck_donation_upload_transition';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_donation_upload_guard BEFORE UPDATE OR DELETE ON donation_proof_uploads
    FOR EACH ROW EXECUTE FUNCTION vl_donation_upload_guard();
