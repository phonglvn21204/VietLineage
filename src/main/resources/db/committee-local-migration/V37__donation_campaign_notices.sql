-- Campaign publication notices have no private contribution yet.
alter table donation_notices alter column donation_id drop not null;
alter table donation_notices add column campaign_id bigint;
alter table donation_notices add constraint fk_donation_notice_campaign
    foreign key (campaign_id) references donation_campaigns(id);
alter table donation_notices add constraint ck_donation_notice_target check (
    (donation_id is not null and campaign_id is null and kind <> 'CAMPAIGN_OPENED')
    or (donation_id is null and campaign_id is not null and entry_id is null
        and owner_only = false and kind = 'CAMPAIGN_OPENED')
);
create index idx_donation_notice_campaign on donation_notices(campaign_id);
