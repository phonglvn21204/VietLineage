-- New databases/rehearsal only until the existing-database rollout is approved.
alter table notifications add constraint uk_notifications_recipient unique (id, user_id);

create table donation_notices (
    id bigserial primary key,
    created_at timestamp(6) not null,
    updated_at timestamp(6) not null,
    donation_id bigint not null,
    entry_id bigint,
    recipient_id bigint not null,
    notification_id bigint not null,
    source_key varchar(80) not null,
    kind varchar(32) not null,
    owner_only boolean not null,
    constraint uk_donation_notice_source unique (source_key, recipient_id),
    constraint uk_donation_notice_entry unique (entry_id, recipient_id),
    constraint uk_donation_notice_notification unique (notification_id),
    constraint ck_donation_notice check (length(source_key) > 0 and length(kind) > 0),
    constraint fk_donation_notice_donation foreign key (donation_id) references donations(id),
    constraint fk_donation_notice_entry foreign key (entry_id) references donation_financial_entries(id),
    constraint fk_donation_notice_entry_scope foreign key (entry_id, donation_id) references donation_financial_entries(id, donation_id),
    constraint fk_donation_notice_recipient foreign key (recipient_id) references users(id),
    constraint fk_donation_notice_notification foreign key (notification_id) references notifications(id),
    constraint fk_donation_notice_notification_recipient foreign key (notification_id, recipient_id) references notifications(id, user_id)
);
create index idx_donation_notice_inbox on donation_notices (recipient_id, id desc);
create index idx_donation_notice_donation on donation_notices (donation_id);

create function donation_notice_immutable() returns trigger language plpgsql as $$
begin
    raise exception using errcode = '23514', constraint = 'ck_donation_notice_immutable',
        message = 'Donation notification provenance is immutable';
end;
$$;
create trigger trg_donation_notice_immutable before update or delete on donation_notices
    for each row execute function donation_notice_immutable();
