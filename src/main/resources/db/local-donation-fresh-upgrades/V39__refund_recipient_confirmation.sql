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

-- Existing private proof infrastructure: dispute files bind to one journal transfer.
alter table donation_proof_uploads add column transfer_entry_id bigint;
alter table donation_proofs add column transfer_entry_id bigint;
alter table donation_proof_uploads add constraint fk_refund_upload_entry
    foreign key (transfer_entry_id, donation_id) references donation_financial_entries(id, donation_id);
alter table donation_proofs add constraint fk_refund_proof_entry
    foreign key (transfer_entry_id, donation_id) references donation_financial_entries(id, donation_id);
alter table donation_proof_uploads add constraint uk_refund_upload_transfer unique (id, transfer_entry_id);
alter table donation_proofs add constraint fk_refund_proof_upload_transfer
    foreign key (upload_id, transfer_entry_id) references donation_proof_uploads(id, transfer_entry_id);
alter table donation_proof_uploads drop constraint ck_donation_proof_upload;
alter table donation_proof_uploads add constraint ck_donation_proof_upload check (
    version >= 0 and expected_donation_version >= 0 and size_bytes between 1 and 5242880
    and mime in ('image/jpeg','image/png','image/webp') and state in ('PENDING','VERIFYING','VERIFIED','FAILED')
    and ((purpose = 'REFUND_TRANSFER' and refund_request_id is not null and transfer_entry_id is null)
    or (purpose in ('DONOR_RECEIPT','REVIEW','ADJUSTMENT') and refund_request_id is null and transfer_entry_id is null)
    or (purpose = 'REFUND_DISPUTE' and refund_request_id is null and transfer_entry_id is not null)));
alter table donation_proofs drop constraint ck_donation_proof;
alter table donation_proofs add constraint ck_donation_proof check (
    size_bytes between 1 and 5242880 and mime in ('image/jpeg','image/png','image/webp')
    and ((purpose = 'REFUND_TRANSFER' and refund_request_id is not null and transfer_entry_id is null)
    or (purpose in ('DONOR_RECEIPT','REVIEW','ADJUSTMENT') and refund_request_id is null and transfer_entry_id is null)
    or (purpose = 'REFUND_DISPUTE' and refund_request_id is null and transfer_entry_id is not null)));
alter table donation_proofs add constraint uk_refund_proof_scope unique (id, transfer_entry_id, actor_id);
alter table donation_refund_receipt_events add column proof_id bigint unique;
alter table donation_refund_receipt_events add constraint fk_receipt_event_proof
    foreign key (proof_id, transfer_entry_id, actor_id) references donation_proofs(id, transfer_entry_id, actor_id);
alter table donation_refund_receipt_events add constraint ck_receipt_event_proof
    check (proof_id is null or state = 'NOT_RECEIVED');
create function donation_refund_upload_binding_guard() returns trigger language plpgsql as $$
begin
    if new.transfer_entry_id is distinct from old.transfer_entry_id then
        raise exception using errcode = '23514', message = 'Refund proof target is immutable';
    end if;
    return new;
end;
$$;
create trigger trg_refund_upload_binding_guard before update on donation_proof_uploads
    for each row execute function donation_refund_upload_binding_guard();
