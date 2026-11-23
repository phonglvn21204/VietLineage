-- Expand only. V1 and legacy financial claims are not rewritten or auto-confirmed.
create table fund_account_identities (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    bank_source varchar(64) not null,
    account_number varchar(64) not null,
    constraint uk_fund_account_identity unique (bank_source, account_number),
    constraint ck_fund_account_identity check (
        length(trim(bank_source)) > 0 and length(trim(account_number)) > 0
    )
);

create table fund_accounts (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    version bigint not null default 0,
    clan_id bigint not null,
    identity_id bigint not null,
    created_by_id bigint not null,
    enabled boolean not null default false,
    constraint uk_fund_account_scope unique (id, clan_id),
    constraint ck_fund_account_version check (version >= 0),
    constraint fk_fund_account_clan foreign key (clan_id) references clans(id),
    constraint fk_fund_account_identity foreign key (identity_id) references fund_account_identities(id),
    constraint fk_fund_account_creator foreign key (created_by_id) references users(id)
);

create table fund_account_versions (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    fund_account_id bigint not null,
    clan_id bigint not null,
    config_version bigint not null,
    holder_name varchar(255) not null,
    recorded_by_id bigint not null,
    constraint uk_fund_account_version unique (fund_account_id, config_version),
    constraint uk_fund_account_version_scope unique (id, clan_id),
    constraint ck_fund_account_snapshot check (config_version >= 0 and length(trim(holder_name)) > 0),
    constraint fk_fund_version_account foreign key (fund_account_id) references fund_accounts(id),
    constraint fk_fund_version_clan foreign key (clan_id) references clans(id),
    constraint fk_fund_version_actor foreign key (recorded_by_id) references users(id),
    constraint fk_fund_version_account_scope foreign key (fund_account_id, clan_id)
        references fund_accounts(id, clan_id)
);

alter table events add constraint uk_events_clan_scope unique (id, clan_id);

create table donation_campaigns (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    version bigint not null default 0,
    clan_id bigint not null,
    event_id bigint,
    fund_account_version_id bigint,
    name varchar(255) not null,
    purpose varchar(2000),
    cancellation_rules varchar(2000),
    support_contact varchar(500),
    status varchar(32) not null default 'DRAFT',
    currency varchar(3) not null default 'VND',
    target_amount numeric,
    opens_at timestamp(6),
    closes_at timestamp(6),
    opened_at timestamp(6),
    closed_at timestamp(6),
    cancelled_at timestamp(6),
    opened_by_id bigint,
    closed_by_id bigint,
    cancelled_by_id bigint,
    cancel_reason varchar(2000),
    constraint uk_donation_campaign_scope unique (id, clan_id),
    constraint uk_donation_campaign_snapshot unique (id, clan_id, fund_account_version_id),
    constraint fk_campaign_clan foreign key (clan_id) references clans(id),
    constraint fk_campaign_event foreign key (event_id) references events(id),
    constraint fk_campaign_event_scope foreign key (event_id, clan_id) references events(id, clan_id),
    constraint fk_campaign_fund_version foreign key (fund_account_version_id) references fund_account_versions(id),
    constraint fk_campaign_fund_scope foreign key (fund_account_version_id, clan_id)
        references fund_account_versions(id, clan_id),
    constraint fk_campaign_open_actor foreign key (opened_by_id) references users(id),
    constraint fk_campaign_close_actor foreign key (closed_by_id) references users(id),
    constraint fk_campaign_cancel_actor foreign key (cancelled_by_id) references users(id),
    constraint ck_donation_campaign check (
        version >= 0 and currency = 'VND' and length(trim(name)) > 0
        and status in ('DRAFT','OPEN','CLOSED','CANCELLED')
        and (target_amount is null or (target_amount > 0 and target_amount = floor(target_amount)
            and target_amount - target_amount = 0))
        and (closes_at is null or (opens_at is not null and closes_at > opens_at))
    ),
    constraint ck_donation_campaign_open check (
        status <> 'OPEN' or (fund_account_version_id is not null and opens_at is not null
        and purpose is not null and length(trim(purpose)) > 0
        and cancellation_rules is not null and length(trim(cancellation_rules)) > 0
        and support_contact is not null and length(trim(support_contact)) > 0)
    ),
    constraint ck_donation_campaign_audit check (
        ((opened_at is null and opened_by_id is null) or (opened_at is not null and opened_by_id is not null))
        and ((closed_at is null and closed_by_id is null)
            or (closed_at is not null and closed_by_id is not null and opened_at is not null))
        and ((status = 'DRAFT' and opened_at is null and closed_at is null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'OPEN' and opened_at is not null and closed_at is null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'CLOSED' and opened_at is not null and closed_at is not null
              and cancelled_at is null and cancelled_by_id is null and cancel_reason is null)
          or (status = 'CANCELLED' and cancelled_at is not null and cancelled_by_id is not null
              and cancel_reason is not null and length(trim(cancel_reason)) > 0))
    )
);

-- A fixed scale rounds before CHECK evaluation (e.g. 1.001 becomes 1.00).
-- Widening preserves every legacy value and lets the whole-VND check see exact input.
alter table donations alter column amount type numeric;
alter table donations
    add column version bigint not null default 0,
    add column record_origin varchar(32) not null default 'LEGACY_UNRECONCILED',
    add column campaign_id bigint,
    add column fund_account_version_id bigint,
    add column confirmed_amount numeric,
    add column refunded_amount numeric,
    add column reserved_refund_amount numeric,
    add column allocated_amount numeric,
    add constraint fk_donation_campaign foreign key (campaign_id) references donation_campaigns(id),
    add constraint fk_donation_fund_version foreign key (fund_account_version_id) references fund_account_versions(id),
    add constraint fk_donation_campaign_scope foreign key (campaign_id, clan_id, fund_account_version_id)
        references donation_campaigns(id, clan_id, fund_account_version_id),
    add constraint ck_donations_version check (version >= 0),
    add constraint ck_donations_origin check (record_origin in ('LEGACY_UNRECONCILED','MVP_RECORDED')),
    add constraint ck_donations_mvp_amounts check (
        (record_origin = 'LEGACY_UNRECONCILED' and campaign_id is null and fund_account_version_id is null
          and confirmed_amount is null and refunded_amount is null and reserved_refund_amount is null
          and allocated_amount is null)
        or (record_origin = 'MVP_RECORDED' and campaign_id is not null and fund_account_version_id is not null
          and currency is not null and currency = 'VND' and status is not null
          and amount > 0 and amount <= 999999999999 and amount = floor(amount)
          and confirmed_amount is not null and refunded_amount is not null
          and reserved_refund_amount is not null and allocated_amount is not null
          and confirmed_amount between 0 and 999999999999 and confirmed_amount = floor(confirmed_amount)
          and refunded_amount >= 0 and refunded_amount = floor(refunded_amount)
          and reserved_refund_amount >= 0 and reserved_refund_amount = floor(reserved_refund_amount)
          and allocated_amount >= 0 and allocated_amount = floor(allocated_amount)
          and refunded_amount + reserved_refund_amount + allocated_amount <= confirmed_amount
          and ((status in ('PENDING','FAILED') and confirmed_amount = 0)
            or (status = 'SUCCESS' and confirmed_amount > 0 and refunded_amount < confirmed_amount)
            or (status = 'REFUNDED' and confirmed_amount > 0 and refunded_amount = confirmed_amount)))
    );

create table donation_commands (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    principal_id bigint not null,
    operation varchar(32) not null,
    idempotency_key varchar(128) not null,
    request_digest varchar(64) not null,
    donation_id bigint not null,
    result_version bigint not null,
    constraint uk_donation_command unique (principal_id, operation, idempotency_key),
    constraint ck_donation_command check (
        result_version >= 0 and length(request_digest) = 64 and length(trim(idempotency_key)) > 0
        and operation in ('CREATE_DONATION','REVIEW','APPROVE_REFUND','RECORD_REFUND','ADJUST','DISPOSITION')
    ),
    constraint fk_donation_command_principal foreign key (principal_id) references users(id),
    constraint fk_donation_command_donation foreign key (donation_id) references donations(id)
);

create index ix_fund_account_clan on fund_accounts(clan_id, id);
create index ix_campaign_clan_state on donation_campaigns(clan_id, status, id);
create index ix_campaign_event on donation_campaigns(event_id);
create index ix_donation_donor_history on donations(donor_id, created_at desc, id desc);
create index ix_donation_clan_history on donations(clan_id, created_at desc, id desc);
create index ix_donation_campaign on donations(campaign_id, id);

-- ORM immutability alone does not protect snapshots against native SQL.
create function donation_reject_mutation() returns trigger language plpgsql as $$
begin
    raise exception using errcode = '23514', constraint = 'ck_donation_append_only',
        message = 'Donation snapshot or applied command is immutable';
end;
$$;
create trigger trg_fund_identity_immutable before update or delete on fund_account_identities
    for each row execute function donation_reject_mutation();
create trigger trg_fund_version_immutable before update or delete on fund_account_versions
    for each row execute function donation_reject_mutation();
create trigger trg_donation_command_immutable before update or delete on donation_commands
    for each row execute function donation_reject_mutation();

create function donation_guard_account_scope() returns trigger language plpgsql as $$
begin
    if row(new.clan_id, new.identity_id, new.created_by_id)
        is distinct from row(old.clan_id, old.identity_id, old.created_by_id) then
        raise exception using errcode = '23514', constraint = 'ck_fund_account_scope_immutable',
            message = 'Fund account scope is immutable';
    end if;
    return new;
end;
$$;
create trigger trg_fund_account_scope before update on fund_accounts
    for each row execute function donation_guard_account_scope();

create function donation_guard_campaign() returns trigger language plpgsql as $$
begin
    if new.clan_id is distinct from old.clan_id then
        raise exception using errcode = '23514', constraint = 'ck_campaign_scope_immutable',
            message = 'Campaign scope is immutable';
    end if;
    if not (new.status = old.status or (old.status = 'DRAFT' and new.status in ('OPEN','CANCELLED'))
        or (old.status = 'OPEN' and new.status in ('CLOSED','CANCELLED'))
        or (old.status = 'CLOSED' and new.status = 'CANCELLED')) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_transition',
            message = 'Campaign transition is not allowed';
    end if;
    if old.status <> 'DRAFT' and row(new.event_id, new.fund_account_version_id, new.name, new.purpose,
        new.cancellation_rules, new.currency, new.target_amount, new.opens_at, new.closes_at,
        new.opened_at, new.opened_by_id) is distinct from row(old.event_id, old.fund_account_version_id,
        old.name, old.purpose, old.cancellation_rules, old.currency, old.target_amount, old.opens_at,
        old.closes_at, old.opened_at, old.opened_by_id) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Published campaign terms are immutable';
    end if;
    if old.status in ('CLOSED','CANCELLED') and row(new.closed_at, new.closed_by_id)
        is distinct from row(old.closed_at, old.closed_by_id) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Campaign closing audit is immutable';
    end if;
    if old.status = 'CANCELLED' and row(new.cancelled_at, new.cancelled_by_id, new.cancel_reason)
        is distinct from row(old.cancelled_at, old.cancelled_by_id, old.cancel_reason) then
        raise exception using errcode = '23514', constraint = 'ck_campaign_frozen_terms',
            message = 'Campaign cancellation audit is immutable';
    end if;
    return new;
end;
$$;
create trigger trg_donation_campaign_guard before update on donation_campaigns
    for each row execute function donation_guard_campaign();

create function donation_guard_record() returns trigger language plpgsql as $$
begin
    if row(new.record_origin, new.amount, new.campaign_id, new.fund_account_version_id,
        new.clan_id, new.donor_id, new.event_id)
        is distinct from row(old.record_origin, old.amount, old.campaign_id, old.fund_account_version_id,
        old.clan_id, old.donor_id, old.event_id) then
        raise exception using errcode = '23514', constraint = 'ck_donation_record_immutable',
            message = 'Donation declaration and scope are immutable';
    end if;
    return new;
end;
$$;
create trigger trg_donation_record_guard before update on donations
    for each row execute function donation_guard_record();
