package com.company.project.module.notification.repository;

import com.company.project.module.donation.repository.DonationNoticeSql;
import com.company.project.module.notification.dto.response.PersonalInboxResponse;
import com.company.project.module.notification.dto.response.PersonalNoticeResponse;
import com.company.project.module.notification.validator.PersonalInboxInput;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PersonalInboxRepository {
    private final EntityManager em;
    private static final String UNION =
            "select n.id, n.id as source_id, 'EVENT' as category, c.id as clan_id, c.name as clan_name, "
            + "'EVENT' as reference_type, e.id as reference_id, e.branch_id, e.event_type as kind, "
            + "e.name as title, n.status, n.created_at, cast(null as varchar) as source_key, "
            + "cast(null as bigint) as refund_id, cast(null as bigint) as issue_id, cast(null as bigint) as campaign_id "
            + EventReminderJobRepository.INBOX_FROM
            + " union all select nt.id, nt.id, 'DONATION', coalesce(c.id,cc.id), coalesce(c.name,cc.name), "
            + "case when d.id is not null then 'DONATION' else 'CAMPAIGN' end, coalesce(d.id,cp.id), "
            + "cast(null as bigint), n.kind, nt.title, nt.status, nt.created_at, n.source_key, financial.refund_request_id, "
            + "case when financial.kind='OPEN_ISSUE' then financial.id when financial.kind='REVIEW_ISSUE' "
            + "then financial.parent_entry_id else null end, cp.id " + DonationNoticeSql.WITH_ENTRY_SCOPE
            + " union all select nt.id, s.id, 'SUCCESSION', c.id, c.name, s.reference_type, s.reference_id, "
            + "case when s.reference_type='PLAN' then p.branch_id when s.reference_type='REQUEST' then r.branch_id "
            + "else s.reference_id end, 'SUCCESSION_UPDATE', nt.title, nt.status, nt.created_at, cast(null as varchar), "
            + "cast(null as bigint), cast(null as bigint), cast(null as bigint) "
            + "from succession_notices s join notifications nt on nt.id=s.notification_id "
            + "join clans c on c.id=s.clan_id "
            + "left join succession_plans p on s.reference_type='PLAN' and p.id=s.reference_id and p.clan_id=c.id "
            + "left join succession_requests r on s.reference_type='REQUEST' and r.id=s.reference_id and r.clan_id=c.id "
            + "where s.recipient_user_id=:userId and nt.user_id=:userId and c.owner_id is not null "
            + "and (c.owner_id=:userId or exists (select 1 from clan_memberships m "
            + "where m.clan_id=c.id and m.user_id=:userId and m.status='ACTIVE'))";
    private static final String FROM = " from (" + UNION + ") inbox where status in ('SENT','READ')";

    public PersonalInboxResponse inbox(Long user, List<Long> branches, PersonalInboxInput input) {
        String filters = filters(input);
        long total = count(user, branches, input, filters + status(input));
        long unread = count(user, branches, input, filters + " and status='SENT'");
        Query query = bind(em.createNativeQuery("select *" + FROM + filters + status(input)
                + " order by created_at " + (input.oldest() ? "asc" : "desc") + ", id "
                + (input.oldest() ? "asc" : "desc")), user, branches, input);
        query.setFirstResult(input.page() * input.size()).setMaxResults(input.size());
        List<?> rows = query.getResultList();
        List<PersonalNoticeResponse> content = rows.stream().map(row -> map((Object[]) row)).toList();
        int pages = Math.toIntExact((total + input.size() - 1) / input.size());
        return new PersonalInboxResponse(content, input.page(), input.size(), total, unread, pages, (long) input.page() + 1 >= pages);
    }

    public Optional<PersonalNoticeResponse> visible(Long user, List<Long> branches, Long id) {
        Query query = base(em.createNativeQuery("select *" + FROM + " and id=:noticeId"), user, branches)
                .setParameter("noticeId", id);
        List<?> rows = query.getResultList();
        return rows.stream().map(row -> map((Object[]) row)).findFirst();
    }

    private long count(Long user, List<Long> branches, PersonalInboxInput input, String filters) {
        return ((Number) bind(em.createNativeQuery("select count(*)" + FROM + filters), user, branches, input)
                .getSingleResult()).longValue();
    }

    private String filters(PersonalInboxInput input) {
        return (!"ALL".equals(input.category()) ? " and category=:category" : "")
                + (input.clanId() != null ? " and clan_id=:clanId" : "")
                + (!input.search().isEmpty() ? " and (lower(title) like :search escape '!' or lower(clan_name) like :search escape '!')" : "");
    }

    private String status(PersonalInboxInput input) {
        return switch (input.status()) {
            case "UNREAD" -> " and status='SENT'";
            case "READ" -> " and status='READ'";
            default -> "";
        };
    }

    private Query bind(Query query, Long user, List<Long> branches, PersonalInboxInput input) {
        base(query, user, branches);
        if (!"ALL".equals(input.category())) {
            query.setParameter("category", input.category());
        }
        if (input.clanId() != null) {
            query.setParameter("clanId", input.clanId());
        }
        if (!input.search().isEmpty()) {
            query.setParameter("search", "%" + input.search().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        }
        return query;
    }

    private Query base(Query query, Long user, List<Long> branches) {
        return query.setParameter("userId", user).setParameter("caller", user)
                .setParameter("branchIds", branches.isEmpty() ? List.of(0L) : branches);
    }

    private PersonalNoticeResponse map(Object[] row) {
        // BaseEntity uses Spring Data's default local auditing clock. Serialize an absolute time
        // so clients do not guess a different timezone for each notification category.
        LocalDateTime time = row[11] instanceof Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) row[11];
        Long refundId = id(row[13]);
        if (refundId == null && row[12] instanceof String source && source.matches("REFUND_RECEIPT:[0-9]+:[0-9]+")) {
            refundId = Long.valueOf(source.split(":")[2]);
        }
        return new PersonalNoticeResponse(id(row[0]), id(row[1]), (String) row[2], id(row[3]), (String) row[4],
                (String) row[5], id(row[6]), id(row[7]), (String) row[8], (String) row[9], (String) row[10],
                time.atZone(ZoneId.systemDefault()).toInstant(),
                id(row[15]), refundId, id(row[14]));
    }

    private Long id(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}
