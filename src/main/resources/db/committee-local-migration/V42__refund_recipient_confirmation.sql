-- Append-only recipient statements; no financial ledger changes.
create table donation_refund_receipt_events (
    id bigserial primary key,
    transfer_entry_id bigint not null references donation_financial_entries(id),
    actor_id bigint not null references users(id),
    previous_version bigint not null check (previous_version >= 0),
    command_key varchar(128) not null,
    state varchar(32) not null check (state in ('RECEIVED','NOT_RECEIVED','UNDER_REVIEW','AWAITING_RECONFIRMATION')),
    reason varchar(2000),
    recorded_at timestamp(6) not null,
    constraint uk_refund_receipt_command unique (transfer_entry_id, actor_id, command_key),
    constraint uk_refund_receipt_previous unique (transfer_entry_id, previous_version),
    constraint ck_refund_receipt_reason check (state = 'RECEIVED' or (reason is not null and length(trim(reason)) > 0))
);
create index idx_refund_receipt_history on donation_refund_receipt_events(transfer_entry_id, id desc);
create function donation_refund_receipt_immutable() returns trigger language plpgsql as $$
begin
    raise exception using errcode = '23514', message = 'Refund receipt statements are immutable';
end;
$$;
create trigger trg_refund_receipt_immutable before update or delete on donation_refund_receipt_events
    for each row execute function donation_refund_receipt_immutable();
