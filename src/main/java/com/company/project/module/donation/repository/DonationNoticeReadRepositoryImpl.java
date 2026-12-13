package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationNotice;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keep authorization, filtering, counting and paging in the database. The previous
 * repeated HQL join graph exhausted ANTLR's Java heap during eager repository creation
 * on Render. Native SQL through EntityManager bypasses the HQL/Spring query parser;
 * only the bounded entity fetch uses a small JPQL query.
 */
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DonationNoticeReadRepositoryImpl implements DonationNoticeReadRepository {
    private static final String SCOPE = DonationNoticeSql.SCOPE;
    private static final String BY_NOTIFICATION = " and nt.id = :id";
    private static final String ORDER = " order by nt.created_at desc, n.id desc";

    private final EntityManager em;

    @Override
    public Page<DonationNotice> inbox(Long caller, Pageable page) {
        Query ids = query("select n.id " + SCOPE + ORDER, caller);
        if (page.isPaged()) {
            ids.setFirstResult(Math.toIntExact(page.getOffset())).setMaxResults(page.getPageSize());
        }
        List<?> rows = ids.getResultList();
        List<DonationNotice> content = fetch(rows.stream()
                .map(DonationNoticeReadRepositoryImpl::idValue).toList());
        long total = count("select count(*) " + SCOPE, caller);
        return new PageImpl<>(content, page, total);
    }

    @Override
    public long unread(Long caller) {
        return count("select count(*) " + SCOPE + " and nt.status = 'SENT'", caller);
    }

    @Override
    public Optional<Long> visibleClan(Long caller, Long id) {
        List<?> rows = query("select coalesce(c.id, cc.id) " + SCOPE + BY_NOTIFICATION, caller)
                .setParameter("id", id).getResultList();
        return rows.stream().findFirst().map(DonationNoticeReadRepositoryImpl::idValue);
    }

    @Override
    public Optional<DonationNotice> visible(Long caller, Long id) {
        // This query is executed again after the service acquires the existing notification lock.
        List<?> ids = query("select n.id " + SCOPE + BY_NOTIFICATION, caller)
                .setParameter("id", id).getResultList();
        return fetch(ids.stream().map(DonationNoticeReadRepositoryImpl::idValue).toList())
                .stream().findFirst();
    }

    private Query query(String sql, Long caller) {
        return em.createNativeQuery(sql).setParameter("caller", caller);
    }

    private long count(String sql, Long caller) {
        return idValue(query(sql, caller).getSingleResult());
    }

    private static Long idValue(Object value) {
        return ((Number) value).longValue();
    }

    private List<DonationNotice> fetch(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        // IDs were selected by the scoped SQL in this transaction, never from the client.
        // Keep notification eager loading and deterministic global inbox ordering.
        return em.createQuery("select n from DonationNotice n join fetch n.notification "
                + "where n.id in :ids order by n.notification.createdAt desc, n.id desc", DonationNotice.class)
                .setParameter("ids", ids).getResultList();
    }
}
