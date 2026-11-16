-- SePay Bank Hub integration. Credentials and provider activation are external configuration.
CREATE TABLE donation_bank_hub_connections (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    clan_id bigint NOT NULL CONSTRAINT fk_bank_hub_connection_clan REFERENCES clans(id),
    environment varchar(16) NOT NULL, company_id varchar(128),
    authorized_by_id bigint CONSTRAINT fk_bank_hub_connection_actor REFERENCES users(id),
    request_id varchar(36), link_token_xid varchar(128), link_purpose varchar(32), pending_account_id varchar(128),
    pending_actor_id bigint CONSTRAINT fk_bank_hub_pending_actor REFERENCES users(id),
    link_started_at timestamptz, link_expires_at timestamptz,
    CONSTRAINT uk_bank_hub_connection_clan UNIQUE (clan_id),
    CONSTRAINT uk_bank_hub_connection_company UNIQUE (environment,company_id),
    CONSTRAINT uk_bank_hub_connection_token UNIQUE (environment,link_token_xid),
    CONSTRAINT uk_bank_hub_connection_scope UNIQUE (id,clan_id,environment),
    CONSTRAINT ck_bank_hub_connection CHECK (version >= 0 AND environment IN ('SANDBOX','LIVE'))
);
CREATE TABLE donation_bank_hub_accounts (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    connection_id bigint NOT NULL CONSTRAINT fk_bank_hub_account_connection REFERENCES donation_bank_hub_connections(id),
    clan_id bigint NOT NULL CONSTRAINT fk_bank_hub_account_clan REFERENCES clans(id),
    environment varchar(16) NOT NULL, provider_account_id varchar(128) NOT NULL,
    bank_code varchar(64) NOT NULL, account_number varchar(64) NOT NULL, holder_name varchar(255) NOT NULL,
    qr_account_number varchar(128), qr_holder_name varchar(255),
    fund_account_id bigint NOT NULL CONSTRAINT fk_bank_hub_account_fund REFERENCES fund_accounts(id),
    authorized_by_id bigint CONSTRAINT fk_bank_hub_account_actor REFERENCES users(id),
    state varchar(32) NOT NULL, verified_at timestamptz, last_event_at bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_bank_hub_account_provider UNIQUE (environment,provider_account_id),
    CONSTRAINT uk_bank_hub_account_fund UNIQUE (fund_account_id),
    CONSTRAINT fk_bank_hub_account_scope FOREIGN KEY (connection_id,clan_id,environment)
        REFERENCES donation_bank_hub_connections(id,clan_id,environment),
    CONSTRAINT fk_bank_hub_account_fund_scope FOREIGN KEY (fund_account_id,clan_id)
        REFERENCES fund_accounts(id,clan_id),
    CONSTRAINT ck_bank_hub_account CHECK (version >= 0 AND last_event_at >= 0
        AND environment IN ('SANDBOX','LIVE') AND state IN ('ACTIVE','INACTIVE','UNLINKED','SUSPENDED'))
);
CREATE TABLE donation_bank_hub_events (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    version bigint NOT NULL DEFAULT 0, environment varchar(16) NOT NULL, event_xid varchar(128) NOT NULL,
    event_type varchar(64) NOT NULL, provider_account_id varchar(128) NOT NULL, link_token_xid varchar(128),
    occurred_at bigint NOT NULL, state varchar(32) NOT NULL, attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    CONSTRAINT uk_bank_hub_event UNIQUE (environment,event_xid),
    CONSTRAINT ck_bank_hub_event CHECK (version >= 0 AND occurred_at > 0 AND attempts >= 0
        AND environment IN ('SANDBOX','LIVE') AND state IN ('RECEIVED','APPLIED','IGNORED','REJECTED'))
);
CREATE INDEX idx_bank_hub_events_pending ON donation_bank_hub_events(environment,state,next_attempt_at,id);

CREATE TABLE donation_payment_intents (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    donation_id bigint NOT NULL CONSTRAINT fk_payment_intent_donation REFERENCES donations(id),
    fund_account_version_id bigint NOT NULL CONSTRAINT fk_payment_intent_fund_version REFERENCES fund_account_versions(id),
    environment varchar(16) NOT NULL, bank_account_xid varchar(128) NOT NULL, bank_code varchar(64) NOT NULL,
    account_number varchar(128) NOT NULL, holder_name varchar(255) NOT NULL,
    payment_code varchar(18) COLLATE "C" NOT NULL, amount numeric NOT NULL,
    issued_at timestamp(6) NOT NULL, expires_at timestamp(6) NOT NULL, status varchar(16) NOT NULL,
    CONSTRAINT uk_donation_payment_intent_donation UNIQUE (donation_id),
    CONSTRAINT uk_donation_payment_intent_code UNIQUE (payment_code),
    CONSTRAINT fk_payment_intent_bank_account FOREIGN KEY (environment,bank_account_xid)
        REFERENCES donation_bank_hub_accounts(environment,provider_account_id),
    CONSTRAINT ck_donation_payment_intent CHECK (environment IN ('SANDBOX','LIVE')
        AND status IN ('PENDING','PAID') AND payment_code ~ '^VL[A-Z0-9]{16}$'
        AND amount > 0 AND amount <= 999999999999 AND amount = floor(amount) AND expires_at > issued_at)
);
CREATE INDEX idx_donation_payment_account ON donation_payment_intents(environment,bank_account_xid,issued_at);

CREATE TABLE donation_sepay_bank_events (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    version bigint NOT NULL DEFAULT 0, environment varchar(16) NOT NULL, bank_account_xid varchar(128) NOT NULL,
    transaction_id varchar(128) COLLATE "C" NOT NULL, gateway varchar(64) NOT NULL, account_number varchar(64) NOT NULL,
    virtual_account varchar(128), payment_code varchar(128), content varchar(2000) NOT NULL,
    transfer_type varchar(8) NOT NULL, amount numeric NOT NULL, reference_code varchar(128),
    bank_occurred_at timestamp(6) NOT NULL, payload_digest varchar(64) NOT NULL,
    status varchar(32) NOT NULL, reason varchar(64), donation_id bigint CONSTRAINT fk_sepay_event_donation REFERENCES donations(id),
    processed_at timestamp(6), last_attempt_at timestamp(6), attempts integer NOT NULL DEFAULT 0,
    review_reason varchar(2000), reviewed_by_id bigint CONSTRAINT fk_sepay_event_reviewer REFERENCES users(id),
    CONSTRAINT uk_sepay_transaction UNIQUE (environment,bank_account_xid,transaction_id),
    CONSTRAINT ck_sepay_bank_event CHECK (version >= 0 AND attempts >= 0 AND environment IN ('SANDBOX','LIVE')
        AND transfer_type IN ('credit','debit') AND status IN ('RECEIVED','CONFIRMED','REVIEW_REQUIRED','IGNORED')
        AND amount >= 0 AND amount <= 999999999999 AND amount = floor(amount) AND length(payload_digest)=64)
);
CREATE INDEX idx_sepay_inbox_pending ON donation_sepay_bank_events(environment,status,id);
CREATE INDEX idx_sepay_inbox_account ON donation_sepay_bank_events(environment,bank_account_xid,id DESC);

CREATE TABLE donation_sepay_reconciliation_cursors (
    id bigserial PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    version bigint NOT NULL DEFAULT 0, environment varchar(16) NOT NULL, bank_account_xid varchar(128) NOT NULL,
    company_id varchar(128) NOT NULL, window_from date, window_to date, next_page integer NOT NULL DEFAULT 1,
    last_completed_through date, lease_token varchar(36), lease_until timestamptz, last_attempt_at timestamptz,
    CONSTRAINT uk_sepay_reconciliation_account UNIQUE (environment,bank_account_xid),
    CONSTRAINT fk_sepay_reconciliation_account FOREIGN KEY (environment,bank_account_xid)
        REFERENCES donation_bank_hub_accounts(environment,provider_account_id),
    CONSTRAINT ck_sepay_reconciliation_cursor CHECK (version >= 0 AND next_page >= 1
        AND environment IN ('SANDBOX','LIVE') AND ((window_from IS NULL AND window_to IS NULL)
        OR (window_from IS NOT NULL AND window_to IS NOT NULL AND window_to >= window_from))
        AND ((lease_token IS NULL AND lease_until IS NULL) OR (lease_token IS NOT NULL AND lease_until IS NOT NULL)))
);

-- Existing manual histories keep their user actor. Provider histories have a typed source and immutable event provenance.
ALTER TABLE donation_bank_transactions ADD COLUMN source varchar(16) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE donation_bank_transactions ADD COLUMN provider_event_id bigint
    CONSTRAINT fk_bank_provider_event REFERENCES donation_sepay_bank_events(id);
ALTER TABLE donation_bank_transactions ALTER COLUMN recorded_by_id DROP NOT NULL;
ALTER TABLE donation_bank_transactions ADD CONSTRAINT ck_bank_recorded_source CHECK (
    (source='MANUAL' AND recorded_by_id IS NOT NULL AND provider_event_id IS NULL)
    OR (source='SEPAY' AND recorded_by_id IS NULL AND provider_event_id IS NOT NULL AND direction='IN'));
CREATE UNIQUE INDEX uk_bank_provider_event ON donation_bank_transactions(provider_event_id) WHERE provider_event_id IS NOT NULL;

ALTER TABLE donation_financial_entries ADD COLUMN source varchar(16) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE donation_financial_entries ADD COLUMN provider_event_id bigint
    CONSTRAINT fk_entry_provider_event REFERENCES donation_sepay_bank_events(id);
ALTER TABLE donation_financial_entries ALTER COLUMN actor_id DROP NOT NULL;
ALTER TABLE donation_financial_entries ADD CONSTRAINT ck_entry_recorded_source CHECK (
    (source='MANUAL' AND actor_id IS NOT NULL AND provider_event_id IS NULL AND kind <> 'SEPAY_RECEIPT')
    OR (source='SEPAY' AND actor_id IS NULL AND provider_event_id IS NOT NULL AND kind='SEPAY_RECEIPT'
        AND proof_id IS NULL AND bank_direction='IN' AND bank_transaction_id IS NOT NULL AND self_reviewed=false
        AND amount IS NOT NULL AND amount > 0));
CREATE UNIQUE INDEX uk_entry_provider_event ON donation_financial_entries(provider_event_id) WHERE provider_event_id IS NOT NULL;
DROP INDEX uk_donation_receipt_consumption;
CREATE UNIQUE INDEX uk_donation_receipt_consumption ON donation_financial_entries(bank_transaction_id)
    WHERE kind IN ('CONFIRM_RECEIPT','REFUND_TRANSFER','SEPAY_RECEIPT');

CREATE FUNCTION vl_sepay_provenance_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE e donation_sepay_bank_events%ROWTYPE; b donation_bank_transactions%ROWTYPE;
BEGIN
    IF NEW.source='SEPAY' THEN
        SELECT * INTO e FROM donation_sepay_bank_events WHERE id=NEW.provider_event_id;
        IF e.id IS NULL OR e.transfer_type <> 'credit' OR e.amount IS DISTINCT FROM NEW.amount
            OR e.donation_id IS DISTINCT FROM NEW.donation_id THEN
            RAISE EXCEPTION 'Bank provider provenance mismatch' USING ERRCODE='23514', CONSTRAINT='ck_sepay_financial_provenance';
        END IF;
        IF TG_TABLE_NAME='donation_bank_transactions' THEN
            IF NEW.reference_namespace IS DISTINCT FROM 'SEPAY_' || e.environment
                OR NEW.reference_scope IS DISTINCT FROM e.bank_account_xid OR NEW.reference_value IS DISTINCT FROM e.transaction_id
                OR NEW.bank_occurred_at IS DISTINCT FROM e.bank_occurred_at THEN
                RAISE EXCEPTION 'Bank provider reference mismatch' USING ERRCODE='23514', CONSTRAINT='ck_sepay_financial_provenance';
            END IF;
        ELSE
            SELECT * INTO b FROM donation_bank_transactions WHERE id=NEW.bank_transaction_id;
            IF b.source IS DISTINCT FROM 'SEPAY' OR b.provider_event_id IS DISTINCT FROM NEW.provider_event_id
                OR b.amount IS DISTINCT FROM NEW.amount THEN
                RAISE EXCEPTION 'Bank provider journal mismatch' USING ERRCODE='23514', CONSTRAINT='ck_sepay_financial_provenance';
            END IF;
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_bank_sepay_provenance BEFORE INSERT ON donation_bank_transactions
    FOR EACH ROW EXECUTE FUNCTION vl_sepay_provenance_guard();
CREATE TRIGGER trg_entry_sepay_provenance BEFORE INSERT ON donation_financial_entries
    FOR EACH ROW EXECUTE FUNCTION vl_sepay_provenance_guard();

CREATE FUNCTION vl_sepay_inbox_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' OR NEW.environment IS DISTINCT FROM OLD.environment
        OR NEW.bank_account_xid IS DISTINCT FROM OLD.bank_account_xid OR NEW.transaction_id IS DISTINCT FROM OLD.transaction_id
        OR NEW.gateway IS DISTINCT FROM OLD.gateway OR NEW.account_number IS DISTINCT FROM OLD.account_number
        OR NEW.virtual_account IS DISTINCT FROM OLD.virtual_account OR NEW.payment_code IS DISTINCT FROM OLD.payment_code
        OR NEW.content IS DISTINCT FROM OLD.content OR NEW.transfer_type IS DISTINCT FROM OLD.transfer_type
        OR NEW.amount IS DISTINCT FROM OLD.amount OR NEW.reference_code IS DISTINCT FROM OLD.reference_code
        OR NEW.bank_occurred_at IS DISTINCT FROM OLD.bank_occurred_at OR NEW.payload_digest IS DISTINCT FROM OLD.payload_digest
        OR NEW.created_at IS DISTINCT FROM OLD.created_at OR (OLD.status='CONFIRMED' AND NEW IS DISTINCT FROM OLD) THEN
        RAISE EXCEPTION 'Bank event financial evidence is immutable' USING ERRCODE='23514', CONSTRAINT='ck_sepay_event_immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_sepay_inbox_immutable BEFORE UPDATE OR DELETE ON donation_sepay_bank_events
    FOR EACH ROW EXECUTE FUNCTION vl_sepay_inbox_immutable();

CREATE FUNCTION vl_sepay_intent_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d donations%ROWTYPE;
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION 'Payment intent cannot be deleted' USING ERRCODE='23514', CONSTRAINT='ck_sepay_intent_immutable';
    END IF;
    IF TG_OP='UPDATE' THEN
        IF NEW.donation_id IS DISTINCT FROM OLD.donation_id OR NEW.fund_account_version_id IS DISTINCT FROM OLD.fund_account_version_id
            OR NEW.environment IS DISTINCT FROM OLD.environment OR NEW.bank_account_xid IS DISTINCT FROM OLD.bank_account_xid
            OR NEW.bank_code IS DISTINCT FROM OLD.bank_code OR NEW.account_number IS DISTINCT FROM OLD.account_number
            OR NEW.holder_name IS DISTINCT FROM OLD.holder_name OR NEW.payment_code IS DISTINCT FROM OLD.payment_code
            OR NEW.amount IS DISTINCT FROM OLD.amount OR NEW.issued_at IS DISTINCT FROM OLD.issued_at
            OR NEW.expires_at IS DISTINCT FROM OLD.expires_at OR NEW.created_at IS DISTINCT FROM OLD.created_at
            OR OLD.status <> 'PENDING' OR NEW.status <> 'PAID' THEN
            RAISE EXCEPTION 'Payment intent terms are immutable' USING ERRCODE='23514', CONSTRAINT='ck_sepay_intent_immutable';
        END IF;
    ELSE
        SELECT * INTO d FROM donations WHERE id=NEW.donation_id;
        IF d.record_origin IS DISTINCT FROM 'MVP_RECORDED' OR d.fund_account_version_id IS DISTINCT FROM NEW.fund_account_version_id
            OR d.amount IS DISTINCT FROM NEW.amount OR NOT EXISTS (
                SELECT 1 FROM donation_bank_hub_accounts a WHERE a.environment=NEW.environment
                AND a.provider_account_id=NEW.bank_account_xid AND a.clan_id=d.clan_id
                AND a.fund_account_id=(SELECT fund_account_id FROM fund_account_versions WHERE id=NEW.fund_account_version_id)) THEN
            RAISE EXCEPTION 'Payment intent scope mismatch' USING ERRCODE='23514', CONSTRAINT='ck_sepay_intent_scope';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_sepay_intent_guard BEFORE INSERT OR UPDATE OR DELETE ON donation_payment_intents
    FOR EACH ROW EXECUTE FUNCTION vl_sepay_intent_guard();
