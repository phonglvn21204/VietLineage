package com.company.project.module.donation.repository;

/** Shared recipient and live resource ACL for donation inbox queries. */
public final class DonationNoticeSql {
    private DonationNoticeSql() {}
    private static final String FROM = """
            from donation_notices n
            join notifications nt on nt.id = n.notification_id
            left join donations d on d.id = n.donation_id
            left join users dd on dd.id = d.donor_id
            left join clans c on c.id = d.clan_id
            left join users o on o.id = c.owner_id
            left join donation_campaigns cp on cp.id = n.campaign_id
            left join clans cc on cc.id = cp.clan_id
            left join users co on co.id = cc.owner_id
            left join events ce on ce.id = cp.event_id
            left join clans ec on ec.id = ce.clan_id
            left join family_members cm on cm.id = ce.related_member_id
            left join family_trees ct on ct.id = cm.family_tree_id
            left join clans tc on tc.id = ct.clan_id
            left join locations loc on loc.id = ce.location_id
            left join clans lc on lc.id = loc.clan_id
            """;

    // Same read policy as the previous HQL, including live owner/membership/event privacy.
    // In particular donor history survives leaving the clan or removal of its owner.
    private static final String VISIBLE = """
            where n.recipient_id = :caller and nt.user_id = :caller
              and (
                (d.record_origin = 'MVP_RECORDED'
                  and ((n.owner_only = true and o.id = :caller)
                    or (n.owner_only = false and dd.id = :caller)))
                or
                (cp.id is not null and co.id is not null
                  and cp.status in ('OPEN', 'CLOSED', 'CANCELLED')
                  and (co.id = :caller or exists (
                    select m.id from clan_memberships m
                    where m.clan_id = cc.id and m.user_id = :caller and m.status = 'ACTIVE'))
                  and (ce.id is null or (
                    ec.id = cc.id and ce.status in ('PUBLISHED', 'CANCELLED')
                    and (cm.id is null or (
                      tc.id = cc.id and cm.erasure_pending = false
                      and cm.direct_identifiers_removed = false and cm.archived = false
                      and cm.merged_into_id is null and cm.visibility = 'MEMBERS_ONLY'))
                    and (loc.id is null or (
                      lc.id = cc.id and loc.visibility in ('PUBLIC', 'MEMBERS_ONLY')))))))
            """;
    public static final String SCOPE = FROM + VISIBLE;
    public static final String WITH_ENTRY_SCOPE = FROM
            + "left join donation_financial_entries financial on financial.id=n.entry_id " + VISIBLE;
}
